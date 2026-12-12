-- Conversations stockent les questions uniquement ; les réponses sont recalculées avec les droits courants.
CREATE TABLE assistant_conversation (
    id uuid PRIMARY KEY,
    -- Propriétaire de la conversation.
    employee_id bigint NOT NULL REFERENCES employee(id) ON DELETE CASCADE,
    -- Rôle utilisé lors de la création.
    role varchar(20) NOT NULL,
    -- Date utilisée pour la durée de conservation de 90 jours.
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_assistant_conversation_owner ON assistant_conversation(employee_id, role, created_at);

CREATE TABLE assistant_conversation_question (
    id bigserial PRIMARY KEY,
    -- Conversation contenant la question.
    conversation_id uuid NOT NULL REFERENCES assistant_conversation(id) ON DELETE CASCADE,
    -- Question saisie par le propriétaire.
    question varchar(1000) NOT NULL,
    -- Langue et contexte de page lors de la question.
    language varchar(2) NOT NULL,
    page_context varchar(20) NOT NULL
);

CREATE INDEX ix_assistant_question_conversation ON assistant_conversation_question(conversation_id, id);
