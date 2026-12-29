export type DocumentCategory =
  | 'pdf'
  | 'word'
  | 'spreadsheet'
  | 'presentation'
  | 'ebook'
  | 'image'
  | 'text'
  | 'archive'
  | 'web'
  | 'email'
  | 'publishing'
  | 'other';

export type CapabilityLevel = 0 | 1 | 2 | 3 | 4 | 5;

export type EngineId =
  | 'pdf_engine'
  | 'text_engine'
  | 'csv_engine'
  | 'image_engine'
  | 'html_sandbox_engine'
  | 'archive_zip_engine'
  | 'office_pending'
  | 'ebook_pending'
  | 'legacy_pending'
  | 'email_pending'
  | 'unsupported';

export type SupportStatus =
  | 'full_viewing'
  | 'basic_viewing'
  | 'archive_browsing'
  | 'text_extraction_only'
  | 'metadata_only'
  | 'unsupported';

export type FormatDefinition = {
  id: string;
  label: string;
  category: DocumentCategory;
  extensions: string[];
  mimeTypes: string[];
  detectionStrategy: string;
  engine: EngineId;
  androidEngine: string;
  level: CapabilityLevel;
  webStatus: SupportStatus;
  offlineSupported: boolean;
  editingSupported: boolean;
  searchSupported: boolean;
  passwordSupported: boolean;
  knownLimitations: string;
  testStatus: 'implemented' | 'pending_verification' | 'planned';
};

export type DocumentErrorCode =
  | 'UnsupportedFormat'
  | 'CorruptedDocument'
  | 'PasswordRequired'
  | 'IncorrectPassword'
  | 'PermissionDenied'
  | 'FileNotFound'
  | 'FileUnavailable'
  | 'FileTooLarge'
  | 'EngineUnavailable'
  | 'RenderingFailed'
  | 'InsufficientStorage'
  | 'OperationCancelled';

export type DocumentError = {
  code: DocumentErrorCode;
  title: string;
  message: string;
  diagnostic?: string;
};

export type ThemeMode = 'system' | 'dark' | 'light';
export type AccentChoice = 'blue' | 'violet';
export type TextScaleChoice = 'compact' | 'default' | 'large';
export type SortField = 'date' | 'name' | 'size' | 'type';
export type ViewMode = 'list' | 'grid';
export type PrimaryTab = 'home' | 'files' | 'saved' | 'settings';

export type DocumentRecord = {
  id: string;
  name: string;
  extension: string;
  mimeType: string;
  detectedMimeType: string;
  signatureLabel: string;
  formatId: string;
  category: DocumentCategory;
  engine: EngineId;
  capabilityLevel: CapabilityLevel;
  sizeBytes: number;
  lastOpenedAt: number;
  addedAt: number;
  source: 'picker' | 'drop' | 'external_intent';
  isFavorite: boolean;
  hasLocalBlob: boolean;
  readingPosition?: {
    page?: number;
    totalPages?: number;
    scrollRatio?: number;
    zoom?: number;
  };
  readOnly: boolean;
};

export type AppPreferences = {
  theme: ThemeMode;
  accent: AccentChoice;
  textScale: TextScaleChoice;
  rememberReadingPosition: boolean;
  defaultViewMode: ViewMode;
};

export const CATEGORY_META: Record<
  DocumentCategory,
  {label: string; shortLabel: string; color: string; bgTint: string}
> = {
  pdf: {label: 'PDF', shortLabel: 'PDF', color: '#EF4444', bgTint: 'rgba(239, 68, 68, 0.14)'},
  word: {label: 'Docs', shortLabel: 'DOC', color: '#2563EB', bgTint: 'rgba(37, 99, 235, 0.14)'},
  spreadsheet: {label: 'Sheets', shortLabel: 'XLS', color: '#16A34A', bgTint: 'rgba(22, 163, 74, 0.14)'},
  presentation: {label: 'Slides', shortLabel: 'PPT', color: '#EA580C', bgTint: 'rgba(234, 88, 12, 0.14)'},
  ebook: {label: 'Books', shortLabel: 'EPUB', color: '#8B5CF6', bgTint: 'rgba(139, 92, 246, 0.14)'},
  image: {label: 'Images', shortLabel: 'IMG', color: '#06B6D4', bgTint: 'rgba(6, 182, 212, 0.14)'},
  text: {label: 'Text', shortLabel: 'TXT', color: '#64748B', bgTint: 'rgba(100, 116, 139, 0.14)'},
  archive: {label: 'Archives', shortLabel: 'ZIP', color: '#475569', bgTint: 'rgba(71, 85, 105, 0.16)'},
  web: {label: 'Web & Data', shortLabel: 'WEB', color: '#06B6D4', bgTint: 'rgba(6, 182, 212, 0.14)'},
  email: {label: 'Email', shortLabel: 'EML', color: '#2563EB', bgTint: 'rgba(37, 99, 235, 0.14)'},
  publishing: {label: 'Publishing', shortLabel: 'PUB', color: '#8B5CF6', bgTint: 'rgba(139, 92, 246, 0.14)'},
  other: {label: 'Other', shortLabel: 'FILE', color: '#64748B', bgTint: 'rgba(100, 116, 139, 0.14)'},
};
