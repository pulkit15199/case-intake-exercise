// All types derived from the real API responses.
// snake_case matches what the Spring backend serialises for extraction output.
// camelCase matches what CatalogResponse and DocumentSummary/Detail serialise.

// ─── Generic JSON ────────────────────────────────────────────────────────────

export type JsonPrimitive = string | number | boolean | null;
export type JsonArray = JsonValue[];
export interface JsonObject { [key: string]: JsonValue }
export type JsonValue = JsonPrimitive | JsonArray | JsonObject;

// ─── Catalog ─────────────────────────────────────────────────────────────────

export interface CatalogOption {
  code: string;
  label: string;
}

export interface CatalogValidation {
  pattern?: string | null;
  min?: number | null;
  max?: number | null;
}

/** The wire values match FieldType.wireValue() in the backend. */
export type FieldType =
  | 'string'
  | 'coded'
  | 'number'
  | 'integer'
  | 'date'
  | 'coded_multi'
  | 'string_list';

export interface CatalogField {
  id: string;
  label: string;
  section: string;
  type: FieldType;
  /** Absent for non-coded types. */
  options?: CatalogOption[] | null;
  validation?: CatalogValidation | null;
  guidance?: string | null;
}

export interface CatalogSection {
  id: string;
  label: string;
}

/** Response from GET /api/catalog */
export interface CatalogResponse {
  catalogVersion: string;
  confidenceLevels: string[];
  sections: CatalogSection[];
  fields: CatalogField[];
  offsetNote: string;
}

// ─── Document list ────────────────────────────────────────────────────────────

/** One entry from GET /api/documents */
export interface DocumentSummary {
  id: string;
  title: string;
  caseCount: number;
  flags: string[];
}

// ─── Extraction output (snake_case — raw pipeline JSON) ───────────────────────

export type FieldStatus = 'extracted' | 'unknown' | 'conflict';
export type ConfidenceLevel = 'high' | 'medium' | 'low';

export interface Provenance {
  quote: string;
  /** Unicode code-point offset, inclusive. */
  start: number;
  /** Unicode code-point offset, exclusive. */
  end: number;
}

export interface ExtractedField {
  status: 'extracted';
  value: JsonValue;
  confidence: ConfidenceLevel;
  provenance: Provenance[];
  note?: string | null;
}

export interface UnknownField {
  status: 'unknown';
  note?: string | null;
}

export interface ConflictField {
  status: 'conflict';
  note?: string | null;
}

export type CaseField = ExtractedField | UnknownField | ConflictField;

export interface CaseData {
  case_index: number;
  label: string;
  fields: Record<string, CaseField>;
}

export interface ExtractionOutput {
  document_id: string;
  catalog_version: string;
  model: string;
  flags: string[];
  cases: CaseData[];
}

/** Response from GET /api/documents/{id} */
export interface DocumentDetail {
  id: string;
  text: string;
  offsetNote?: string | null;
  /** null when no extraction output file exists yet. */
  extraction?: ExtractionOutput | null;
}
