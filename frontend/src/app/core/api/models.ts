// Response shapes of the backend API (pt.klx.learninghub.*). Business values are computed server-side only.

export type Role = 'EMPLOYEE' | 'MANAGER' | 'TRAINING' | 'FINANCE';
export type ComplianceState = 'COMPLIANT' | 'AT_RISK' | 'NON_COMPLIANT' | 'UNRESOLVED' | 'NOT_APPLICABLE' | 'INACTIVE';
export type AssistantPageContext =
  | 'GENERAL'
  | 'TEAM_DASHBOARD'
  | 'APPROVALS'
  | 'LEARNING_PATHS'
  | 'KPI_DASHBOARD';

export interface Rate {
  numerator: number;
  denominator: number;
}

export interface DemoSession {
  role: Role;
  email: string;
}

export interface LoginResponse {
  token: string;
  expiresAt: string;
  role: Role;
  employeeId: number;
  email: string;
  name: string;
}

export interface Me {
  employeeId: number;
  name: string;
  email: string;
  role: Role;
  primaryBu: string | null;
  expiresAt: string;
  referenceDate: string;
  hasDirectReports: boolean;
}

export interface Summary {
  obligationRate: Rate;
  employeeRate: Rate;
  employeeStatus: Record<string, number>;
  obligationState: Record<string, number>;
  activeHeadcount: number;
}

export interface BuSummary {
  bu: string;
  summary: Summary;
}

export interface TrainingRate {
  courseId: string;
  rate: Rate;
}

export interface Person {
  id: number;
  name: string;
  email: string;
  primaryBu: string | null;
  team: string | null;
  role: string | null;
  jobTitle: string | null;
  category: string;
  managerName: string | null;
  active: boolean;
}

export interface Evidence {
  activityId: number;
  provider: string;
  sourceFile: string;
  sourceRow: number;
  completionDate: string | null;
}

export interface ObligationView {
  key: string;
  kind: 'TRAINING' | 'CERTIFICATION';
  courseId: string | null;
  title: string | null;
  certificationId: string | null;
  sources: string[];
  targetDate: string | null;
  completionDate: string | null;
  trainingStatus: string;
  state: ComplianceState;
  windowDays: number;
  daysToTarget: number | null;
  progress: number | null;
  targetDateRule: string | null;
  evidence: Evidence[];
  courseActive: boolean;
}

export interface AssignmentView {
  id: number;
  type: 'RECOMMENDATION' | 'VOLUNTARY' | 'MANDATORY';
  status: string;
  courseId: string;
  title: string | null;
  assignedDate: string;
  targetDate: string | null;
  assignedBy: string | null;
  url: string | null;
  courseActive: boolean;
}

export interface PlatformView {
  provider: string;
  activityRows: number;
  association: boolean;
  entitlement: string;
  renewalDate: string | null;
}

export interface ActivityView {
  id: number;
  provider: string;
  content: string | null;
  courseId: string | null;
  activityDate: string | null;
  completionDate: string | null;
  completed: boolean;
  progress: number | null;
  hours: number | null;
  sourceFile: string;
  sourceRow: number;
  requestId: string | null;
}

export interface ModuleStatus {
  moduleId: string;
  courseId: string;
  mandatory: boolean;
  sequence: number;
  completed: boolean;
  completionDate: string | null;
  evidenceIds: number[];
}

export interface PathProgress {
  pathId: string;
  employeeId: number;
  completedMandatory: number;
  totalMandatory: number;
  progress: number | null;
  status: string;
  validationError: string | null;
  modules: ModuleStatus[];
}

export interface Certification {
  id: string;
  employeeId: number;
  employeeName: string | null;
  name: string;
  issuer: string;
  obtainedDate: string;
  expiryDate: string | null;
  roleRelevant: boolean;
  validationState: 'PENDING' | 'VALIDATED' | 'REJECTED';
  validatedAt: string | null;
  validatedBy: string | null;
  evidenceReference: string;
  costEur: number | null;
  replacesId: string | null;
  replacedById: string | null;
}

export interface Decision {
  sequence: number;
  role: Role;
  decision: 'APPROVED' | 'REJECTED';
  decisionDate: string;
  actor: string;
}

export interface RequestLearningEvidence {
  activityRecords: number;
  completedActivities: number;
  observedHours: number | null;
  recordsMissingHours: number;
  latestActivityDate: string | null;
}

export interface RequestLearningRecommendation {
  suggestion: 'APPROVE' | 'REVIEW';
  progressPercent: number | null;
  courses: number;
  completedCourses: number;
  incompleteRecords: number;
  missingDateRecords: number;
  missingIdentityRecords: number;
  missingProgressRecords: number;
  periodStart: string;
  periodEnd: string;
}

export interface TrainingRequest {
  id: string;
  employeeId: number;
  employeeName: string | null;
  courseId: string | null;
  courseTitle: string | null;
  certificationId: string | null;
  certificationName: string | null;
  requestDate: string;
  costEur: number | null;
  durationHours: number | null;
  justification: string | null;
  costCentre: string | null;
  state: 'PENDING' | 'APPROVED' | 'REJECTED';
  nextRole: Role | null;
  stages: Role[];
  decisions: Decision[];
  paid: boolean;
  implemented: boolean;
  seededState: string | null;
  learningEvidence: RequestLearningEvidence | null;
  learningRecommendation: RequestLearningRecommendation | null;
}

export interface Profile {
  person: Person;
  status: ComplianceState;
  buBucket: string | null;
  eligibilityDiagnostic: string | null;
  targetGroup: string | null;
  obligations: ObligationView[];
  recommendations: AssignmentView[];
  enrolments: AssignmentView[];
  certifications: Certification[];
  platforms: PlatformView[];
  history: ActivityView[];
  paths: PathProgress[];
  requests: TrainingRequest[];
  referenceDate: string;
}

export interface PersonRow {
  id: number;
  name: string;
  primaryBu: string | null;
  buBucket: string;
  category: string;
  team: string | null;
  status: ComplianceState;
  obligations: number;
  atRisk: number;
  overdue: number;
  nextDeadline: string | null;
  nextDeadlineTitle: string | null;
}

export interface TeamView {
  summary: Summary;
  members: PersonRow[];
  referenceDate: string;
}

export interface CompanyView {
  summary: Summary;
  byBu: BuSummary[];
  byTraining: TrainingRate[];
  people: PersonRow[];
  totalPeople: number;
  page: number;
  size: number;
  referenceDate: string;
  businessUnits: string[];
}

export interface Kpis {
  intervalStart: string;
  intervalEnd: string;
  activeEmployees: number;
  trainingRequests: number;
  approvedRequests: number;
  implementedTrainings: number;
  implementationRate: Rate;
  trainingStatus: Record<string, number>;
  totalHours: number;
  recordsWithHours: number;
  recordsMissingHours: number;
  averageHours: number | null;
  distinctCourses: number;
  participations: number;
  implementedRequestIds: string[];
  coverage: { provider: string; from: string | null; to: string | null; rows: number }[];
  undatedRecords: number;
}

export interface KpiView {
  filters: { scope: string; businessUnit: string | null; category: string | null; employeeId: number | null };
  kpis: Kpis;
  compliance: Summary;
  complianceByBu: BuSummary[];
  referenceDate: string;
}

export interface Course {
  courseId: string;
  provider: string;
  providerContentId: string | null;
  title: string;
  description: string | null;
  category: string | null;
  durationHours: number | null;
  costEur: number | null;
  active: boolean;
  externalUrl: string | null;
  version: number;
  openMandatoryObligations: number;
}

export interface Page<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
}

export interface AppNotification {
  id: number;
  type: string;
  params: Record<string, unknown>;
  link: string | null;
  createdAt: string;
  read: boolean;
}

export interface ConfigParam {
  key: string;
  value: string;
  defaultValue: string;
  type: string;
  updatedBy: string | null;
}

export interface Approver {
  role: Role;
  employeeId: number;
  name: string;
  email: string;
}

export interface AuditRow {
  id: number;
  occurredAt: string;
  actor: string;
  actorRole: string;
  action: string;
  entityType: string;
  entityId: string;
  subjectEmployeeId: number | null;
  sourceFile: string | null;
  sourceRow: number | null;
  before: string | null;
  after: string | null;
  details: string | null;
}

export interface IfcamRun {
  id: number;
  runAt: string;
  actor: string;
  referenceDate: string;
  stats: Record<string, number>;
}

export interface IfcamException {
  externalId: string | null;
  code: string;
  detail: string | null;
}

export interface PathDefinition {
  pathId: string;
  pathName: string;
  modules: { pathId: string; pathName: string; moduleId: string; courseId: string; mandatory: boolean; sequence: number }[];
  mandatoryModules: number;
  assignedPeople: number;
}

export interface AssignedProgress {
  assignment: { id: string; employeeId: number; pathId: string; assignedDate: string; targetDate: string | null };
  employeeName: string;
  progress: PathProgress;
}

export interface AssistantFact {
  key: string;
  value: unknown;
}

export interface AssistantAnswer {
  intent: string;
  language: string;
  source: 'AI' | 'RULES';
  text: string;
  ruleText: string;
  facts: AssistantFact[];
  scope: string;
  referenceDate: string;
  injectionDetected: boolean;
  refused: boolean;
  aiConfigured: boolean;
  aiAttempted: boolean;
  aiRejectedReason: string | null;
  model: string | null;
  suggestions: string[];
}

export interface ImportBatch {
  id: number;
  provider: string;
  file_name: string;
  imported_at: string;
  actor: string;
  rows_read: number;
  rows_new: number;
  rows_duplicate: number;
  rows_unresolved: number;
  rows_rejected: number;
}

export interface ImportResult {
  batchId: number;
  provider: string;
  fileName: string;
  read: number;
  created: number;
  duplicates: number;
  unresolved: number;
  rejected: number;
  missingHours: number;
}

export interface DiagnosticSummary {
  source_file: string;
  severity: string;
  code: string;
  count: number;
}

export interface ProblemDetail {
  status: number;
  code?: string;
  detail?: string;
  title?: string;
  fields?: Record<string, string>;
}
