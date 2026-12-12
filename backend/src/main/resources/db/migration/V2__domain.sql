-- KLX Learning Hub - domain schema (ARCHITECTURE.md §5.3).
-- Source data keeps provenance (file, row); derived results (compliance, KPIs) are computed
-- deterministically from these tables and are not stored, except notification transition state.

-- ---------------------------------------------------------------- configuration
CREATE TABLE app_config (
    config_key   text        PRIMARY KEY,
    config_value text        NOT NULL,
    default_value text       NOT NULL,
    value_type   text        NOT NULL CHECK (value_type IN ('DATE','INT','DECIMAL','TEXT')),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    updated_by   text
);

INSERT INTO app_config (config_key, config_value, default_value, value_type) VALUES
  ('reference_date',              '2026-12-10', '2026-12-10', 'DATE'),
  ('interval_start',              '2026-01-01', '2026-01-01', 'DATE'),
  ('interval_end',                '2026-12-10', '2026-12-10', 'DATE'),
  ('short_course_max_hours',      '20',         '20',         'DECIMAL'),
  ('warning_window_short_days',   '15',         '15',         'INT'),
  ('warning_window_long_days',    '30',         '30',         'INT'),
  ('certification_window_days',   '60',         '60',         'INT'),
  ('default_initial_deadline_days','30',        '30',         'INT'),
  ('reminder_cooldown_days',      '0',          '0',          'INT'),
  ('ifcam_domain',                '462',        '462',        'TEXT'),
  ('ifcam_new_prefix',            'NEW-',       'NEW-',       'TEXT'),
  ('ifcam_default_language',      '2',          '2',          'TEXT'),
  ('prm_fallback_external_id',    'I9000035',   'I9000035',   'TEXT');

-- ---------------------------------------------------------------- imports & provenance
CREATE TABLE import_batch (
    id            bigserial   PRIMARY KEY,
    provider      text        NOT NULL,
    file_name     text        NOT NULL,
    content_hash  text        NOT NULL,
    imported_at   timestamptz NOT NULL DEFAULT now(),
    actor         text        NOT NULL,
    rows_read     int         NOT NULL DEFAULT 0,
    rows_new      int         NOT NULL DEFAULT 0,
    rows_duplicate int        NOT NULL DEFAULT 0,
    rows_unresolved int       NOT NULL DEFAULT 0,
    rows_rejected int         NOT NULL DEFAULT 0
);

CREATE TABLE import_diagnostic (
    id          bigserial PRIMARY KEY,
    batch_id    bigint    REFERENCES import_batch(id),
    source_file text      NOT NULL,
    source_row  int,
    severity    text      NOT NULL CHECK (severity IN ('INFO','WARNING','ERROR')),
    code        text      NOT NULL,
    message     text      NOT NULL,
    subject     text
);
CREATE INDEX ix_diag_code ON import_diagnostic(code);

-- ---------------------------------------------------------------- organisation
CREATE TABLE employee (
    id                  bigserial PRIMARY KEY,
    person_key          text      NOT NULL UNIQUE,      -- current canonical email (lower case)
    full_name           text      NOT NULL,
    employee_type       text,
    internal_code       text,
    external_code       text,
    organization        text,
    business_unit       text,                         -- raw (after aliases)
    primary_bu          text,                         -- first BU in source order
    other_bu            text,
    team                text,
    email               text,
    email_klx           text,
    client_email        text,
    profile             text,
    role                text,
    job_title           text,
    manager_name        text,
    manager_email       text,
    manager_id          bigint    REFERENCES employee(id),
    entry_date          date,
    internalization_date date,
    leave_date          date,
    is_active_flag      boolean   NOT NULL,
    gender              text,
    date_of_birth       date,
    source_file         text      NOT NULL,
    source_row          int       NOT NULL,
    CHECK (manager_id IS NULL OR manager_id <> id)
);
CREATE INDEX ix_employee_manager ON employee(manager_id);
CREATE INDEX ix_employee_bu ON employee(primary_bu);

-- every e-mail that identifies a person (current, historical via contract history or movements)
CREATE TABLE employee_alias (
    email       text   PRIMARY KEY,
    employee_id bigint NOT NULL REFERENCES employee(id),
    origin      text   NOT NULL CHECK (origin IN ('HR','CONTRACT_HISTORY','MOVEMENT'))
);
CREATE INDEX ix_alias_employee ON employee_alias(employee_id);

CREATE TABLE contract_history (
    id               bigserial PRIMARY KEY,
    person_reference text      NOT NULL,
    source_row       int       NOT NULL,
    data             jsonb     NOT NULL
);

CREATE TABLE employee_movement (
    movement_id       text        PRIMARY KEY,
    scenario          text        NOT NULL,
    effective_date    date        NOT NULL,
    email_before      text,
    external_id_before text,
    before_json       jsonb       NOT NULL,
    after_json        jsonb       NOT NULL,
    applied_at        timestamptz,
    applied_employee_id bigint    REFERENCES employee(id)
);

CREATE TABLE ifcam_structure (
    business_unit  text PRIMARY KEY,
    structure_name text NOT NULL
);

CREATE TABLE pifor_target_group (
    target_group text PRIMARY KEY,
    category     text NOT NULL,
    codes        text NOT NULL
);

CREATE TABLE pifor_rule (
    priority     int  PRIMARY KEY,
    category     text NOT NULL CHECK (category IN ('KLx_Int','KLx_Ext')),
    primary_bu   text NOT NULL,
    role_regex   text NOT NULL,
    target_group text NOT NULL
);
INSERT INTO pifor_rule VALUES
  (10,'KLx_Int','Corporate Services','head of|codir','CS - Risk (HeadOf)'),
  (20,'KLx_Int','Corporate Services','risk.*assistant','CS - Risk (Assistant)'),
  (25,'KLx_Int','CACIB','prm','PRM CACIB'),
  (30,'KLx_Int','*','head of|prm|sourcing|facilities|procurement','HeadOf+PRM+Sourcing+Facilities+Procurement'),
  (40,'KLx_Int','Corporate Services','.*','CS-All'),
  (50,'KLx_Int','CACIB','.*','Operational CACIB'),
  (60,'KLx_Int','*','.*','Operational (w/o CACIB)'),
  (70,'KLx_Ext','CACIB','.*','KLx-ext CACIB'),
  (80,'KLx_Ext','*','.*','KLx-ext (W/o CACIB)');

CREATE TABLE bu_alias (
    source_bu    text PRIMARY KEY,
    canonical_bu text NOT NULL
);
INSERT INTO bu_alias VALUES ('AZQORE BPO','AZQORE'), ('CAIWE Client Data','CAIWM'), ('CAA - OneShot','One Shot');

-- previous IFCAM directory, kept verbatim (normalised at comparison time)
CREATE TABLE ifcam_previous_directory (
    row_no int   PRIMARY KEY,
    data   jsonb NOT NULL
);

-- ---------------------------------------------------------------- catalogue
CREATE TABLE course (
    course_id           text          PRIMARY KEY,
    provider            text          NOT NULL,
    provider_content_id text,
    title               text          NOT NULL,
    description         text,
    category            text,
    duration_hours      numeric(12,6),
    cost_eur            numeric(12,2) NOT NULL DEFAULT 0 CHECK (cost_eur >= 0),
    active              boolean       NOT NULL DEFAULT true,
    external_url        text,
    url_provenance      text,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    version             int           NOT NULL DEFAULT 0,
    CHECK (NOT active OR (provider <> '' AND external_url IS NOT NULL AND external_url <> ''))
);
CREATE INDEX ix_course_provider_content ON course(provider, provider_content_id);
CREATE SEQUENCE course_seq START 10000;

CREATE TABLE pifor_course_mapping (
    pifor_code            text PRIMARY KEY,
    course_id             text NOT NULL REFERENCES course(course_id),
    provider_content_id   text,
    initial_deadline_days int  NOT NULL CHECK (initial_deadline_days >= 0)
);

-- ---------------------------------------------------------------- learning activity
CREATE TABLE learning_activity (
    id               bigserial     PRIMARY KEY,
    provider         text          NOT NULL CHECK (provider IN ('IFCAM','LinkedIn','Pluralsight','Supplementary')),
    source_key       text          NOT NULL,          -- content hash + occurrence: idempotent re-import
    batch_id         bigint        NOT NULL REFERENCES import_batch(id),
    source_file      text          NOT NULL,
    source_row       int           NOT NULL,
    source_email     text,
    employee_id      bigint        REFERENCES employee(id),
    identity_status  text          NOT NULL CHECK (identity_status IN ('RESOLVED','UNMATCHED','AMBIGUOUS','MISSING_EMAIL')),
    content_id       text,
    content_name     text,
    course_id        text          REFERENCES course(course_id),
    registration_start date,
    registration_end date,
    completion_date  date,
    completed        boolean       NOT NULL DEFAULT false,
    progress         numeric(9,4),
    hours            numeric(14,6),                   -- observed hours; NULL = missing, never 0
    estimated_hours  numeric(14,6),
    activity_date    date,
    request_id       text,
    raw_timestamps   text,
    UNIQUE (provider, source_key)
);
CREATE INDEX ix_activity_employee ON learning_activity(employee_id);
CREATE INDEX ix_activity_course ON learning_activity(course_id);
CREATE INDEX ix_activity_request ON learning_activity(request_id);

-- ---------------------------------------------------------------- assignments
CREATE TABLE assignment (
    id              bigserial   PRIMARY KEY,
    source_id       text        UNIQUE,
    employee_id     bigint      NOT NULL REFERENCES employee(id),
    course_id       text        NOT NULL REFERENCES course(course_id),
    assignment_type text        NOT NULL CHECK (assignment_type IN ('MANDATORY','RECOMMENDATION','VOLUNTARY')),
    status          text        NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','ACCEPTED','DECLINED')),
    assigned_date   date        NOT NULL,
    target_date     date,
    assigned_by     text,
    assigned_by_role text,
    batch_ref       text,
    accepted_at     timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CHECK (assignment_type <> 'MANDATORY' OR target_date IS NOT NULL)
);
CREATE INDEX ix_assignment_employee ON assignment(employee_id);

-- ---------------------------------------------------------------- requests & approvals
CREATE TABLE approver_config (
    approval_role text   PRIMARY KEY CHECK (approval_role IN ('TRAINING','FINANCE')),
    employee_id   bigint NOT NULL REFERENCES employee(id),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    updated_by    text
);

CREATE TABLE certification (
    id                 text        PRIMARY KEY,
    employee_id        bigint      NOT NULL REFERENCES employee(id),
    name               text        NOT NULL,
    issuer             text        NOT NULL,
    obtained_date      date        NOT NULL,
    expiry_date        date,
    role_relevant      boolean     NOT NULL,
    validation_state   text        NOT NULL CHECK (validation_state IN ('PENDING','VALIDATED','REJECTED')),
    validated_at       date,
    validated_by       text,
    evidence_reference text        NOT NULL CHECK (evidence_reference <> ''),
    cost_eur           numeric(12,2) NOT NULL DEFAULT 0 CHECK (cost_eur >= 0),
    replaces_id        text        REFERENCES certification(id),
    provenance         text,
    created_at         timestamptz NOT NULL DEFAULT now(),
    CHECK (expiry_date IS NULL OR expiry_date >= obtained_date),
    CHECK (replaces_id IS NULL OR replaces_id <> id)
);
CREATE INDEX ix_cert_employee ON certification(employee_id);
CREATE SEQUENCE certification_seq START 1000;

CREATE TABLE training_request (
    id               text          PRIMARY KEY,
    employee_id      bigint        NOT NULL REFERENCES employee(id),
    course_id        text          REFERENCES course(course_id),
    certification_id text          REFERENCES certification(id),
    request_date     date          NOT NULL,
    cost_eur         numeric(12,2) NOT NULL CHECK (cost_eur >= 0),
    currency         text          NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    duration_hours   numeric(12,4),
    justification    text          NOT NULL,
    cost_centre      text,
    seeded_state     text,
    provenance       text,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    CHECK ((course_id IS NULL) <> (certification_id IS NULL))
);
CREATE INDEX ix_request_employee ON training_request(employee_id);
CREATE SEQUENCE request_seq START 1000;

CREATE TABLE approval_decision (
    id            bigserial   PRIMARY KEY,
    source_id     text        UNIQUE,
    request_id    text        NOT NULL REFERENCES training_request(id),
    sequence      int         NOT NULL CHECK (sequence BETWEEN 1 AND 3),
    approval_role text        NOT NULL CHECK (approval_role IN ('MANAGER','TRAINING','FINANCE')),
    decision      text        NOT NULL CHECK (decision IN ('APPROVED','REJECTED')),
    decision_date date        NOT NULL,
    actor         text,                                -- NULL for seeded role-level history
    comment       text,
    created_at    timestamptz NOT NULL DEFAULT now(),
    UNIQUE (request_id, sequence)
);

-- ---------------------------------------------------------------- platform access & paths
CREATE TABLE platform_access (
    id           text   PRIMARY KEY,
    employee_id  bigint REFERENCES employee(id),
    source_email text   NOT NULL,
    provider     text   NOT NULL,
    state        text   NOT NULL CHECK (state IN ('Active','Inactive')),
    renewal_date date
);

CREATE TABLE learning_path (
    path_id   text PRIMARY KEY,
    path_name text NOT NULL
);

CREATE TABLE learning_path_module (
    path_id   text    NOT NULL REFERENCES learning_path(path_id),
    module_id text    NOT NULL,
    course_id text    NOT NULL REFERENCES course(course_id),
    mandatory boolean NOT NULL,
    sequence  int     NOT NULL,
    PRIMARY KEY (path_id, module_id)
);

CREATE TABLE learning_path_assignment (
    id            text   PRIMARY KEY,
    employee_id   bigint NOT NULL REFERENCES employee(id),
    path_id       text   NOT NULL REFERENCES learning_path(path_id),
    assigned_date date   NOT NULL,
    target_date   date
);

-- ---------------------------------------------------------------- notifications
CREATE TABLE notification (
    id           bigserial   PRIMARY KEY,
    recipient_id bigint      NOT NULL REFERENCES employee(id),
    recipient_role text      NOT NULL CHECK (recipient_role IN ('EMPLOYEE','MANAGER','TRAINING','FINANCE')),
    type         text        NOT NULL,
    params       jsonb       NOT NULL DEFAULT '{}'::jsonb,
    link         text,
    dedup_key    text        NOT NULL UNIQUE,
    created_at   timestamptz NOT NULL DEFAULT now(),
    read_at      timestamptz
);
CREATE INDEX ix_notification_recipient ON notification(recipient_id, recipient_role);

-- last compliance state seen per obligation, to notify only real transitions
CREATE TABLE compliance_state_seen (
    obligation_key text PRIMARY KEY,
    employee_id    bigint NOT NULL REFERENCES employee(id),
    state          text   NOT NULL,
    updated_at     timestamptz NOT NULL DEFAULT now()
);

-- ---------------------------------------------------------------- IFCAM runs
CREATE TABLE ifcam_run (
    id            bigserial   PRIMARY KEY,
    run_at        timestamptz NOT NULL DEFAULT now(),
    actor         text        NOT NULL,
    reference_date date       NOT NULL,
    directory_csv bytea       NOT NULL,
    change_report bytea       NOT NULL,
    stats         jsonb       NOT NULL,
    exceptions    jsonb       NOT NULL
);

-- ---------------------------------------------------------------- security
CREATE TABLE revoked_token (
    jti        text        PRIMARY KEY,
    expires_at timestamptz NOT NULL
);

-- ---------------------------------------------------------------- audit (append-only)
CREATE TABLE audit_event (
    id          bigserial   PRIMARY KEY,
    occurred_at timestamptz NOT NULL DEFAULT now(),
    actor       text        NOT NULL,
    actor_role  text        NOT NULL,
    action      text        NOT NULL,
    entity_type text        NOT NULL,
    entity_id   text,
    subject_employee_id bigint,
    source_file text,
    source_row  int,
    before_value jsonb,
    after_value  jsonb,
    details     jsonb
);
CREATE INDEX ix_audit_subject ON audit_event(subject_employee_id);
CREATE INDEX ix_audit_entity ON audit_event(entity_type, entity_id);

CREATE FUNCTION audit_event_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
  RAISE EXCEPTION 'audit_event is append-only';
END $$;

CREATE TRIGGER trg_audit_no_update BEFORE UPDATE OR DELETE ON audit_event
  FOR EACH ROW EXECUTE FUNCTION audit_event_immutable();
CREATE TRIGGER trg_audit_no_truncate BEFORE TRUNCATE ON audit_event
  FOR EACH STATEMENT EXECUTE FUNCTION audit_event_immutable();
