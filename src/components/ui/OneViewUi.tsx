import React from 'react';
import {
  FileText,
  FileSpreadsheet,
  Presentation,
  BookOpen,
  Image as ImageIcon,
  FileCode2,
  FolderArchive,
  Globe,
  Mail,
  File,
  MoreVertical,
  Star,
  AlertCircle,
  Loader2,
  Search,
  X,
  ArrowRight,
} from 'lucide-react';
import {CATEGORY_META, type DocumentCategory, type DocumentRecord} from '../../core/models';
import {formatFileSize, formatRelativeDate} from '../../core/formatters';

export function OneViewMark({size = 32}: {size?: number}) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 40 40"
      fill="none"
      aria-hidden="true"
      className="shrink-0"
    >
      <rect width="40" height="40" rx="11" fill="var(--ov-accent)" />
      <rect x="10" y="9" width="15" height="19" rx="3.5" fill="white" fillOpacity="0.45" />
      <rect x="15" y="12" width="15" height="19" rx="3.5" fill="white" />
      <rect x="18.5" y="17.5" width="8" height="2" rx="1" fill="var(--ov-accent)" />
      <rect x="18.5" y="21.5" width="6" height="2" rx="1" fill="#8B5CF6" />
      <rect x="18.5" y="25.5" width="4.5" height="2" rx="1" fill="var(--ov-accent)" fillOpacity="0.6" />
    </svg>
  );
}

export function CategoryIcon({
  category,
  size = 18,
}: {
  category: DocumentCategory;
  size?: number;
}) {
  const color = CATEGORY_META[category].color;
  switch (category) {
    case 'pdf':
      return <FileText size={size} style={{color}} strokeWidth={1.9} />;
    case 'word':
      return <FileText size={size} style={{color}} strokeWidth={1.9} />;
    case 'spreadsheet':
      return <FileSpreadsheet size={size} style={{color}} strokeWidth={1.9} />;
    case 'presentation':
      return <Presentation size={size} style={{color}} strokeWidth={1.9} />;
    case 'ebook':
      return <BookOpen size={size} style={{color}} strokeWidth={1.9} />;
    case 'image':
      return <ImageIcon size={size} style={{color}} strokeWidth={1.9} />;
    case 'text':
      return <FileCode2 size={size} style={{color}} strokeWidth={1.9} />;
    case 'archive':
      return <FolderArchive size={size} style={{color}} strokeWidth={1.9} />;
    case 'web':
      return <Globe size={size} style={{color}} strokeWidth={1.9} />;
    case 'email':
      return <Mail size={size} style={{color}} strokeWidth={1.9} />;
    default:
      return <File size={size} style={{color}} strokeWidth={1.9} />;
  }
}

export function OneViewSearchBar({
  value,
  onChange,
  placeholder = 'Search documents...',
  autoFocus = false,
}: {
  value: string;
  onChange: (v: string) => void;
  placeholder?: string;
  autoFocus?: boolean;
}) {
  return (
    <label className="relative flex items-center w-full group">
      <Search
        size={18}
        className="pointer-events-none absolute left-4 text-[var(--ov-muted)] group-focus-within:text-[var(--ov-accent)] transition-colors"
        strokeWidth={1.9}
      />
      <input
        type="search"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        placeholder={placeholder}
        autoFocus={autoFocus}
        className="w-full h-12 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] pl-11 pr-10 text-[15px] text-[var(--ov-text)] placeholder:text-[var(--ov-muted)] focus:outline-none focus:border-[var(--ov-accent)] focus:ring-3 focus:ring-[var(--ov-accent-soft)] transition-all shadow-[var(--ov-shadow-sm)]"
      />
      {value && (
        <button
          type="button"
          onClick={() => onChange('')}
          aria-label="Clear search"
          className="absolute right-2 min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
        >
          <X size={16} />
        </button>
      )}
    </label>
  );
}

export function OneViewSectionHeader({
  title,
  subtitle,
  actionLabel,
  onAction,
  headingLevel = 'h2',
}: {
  title: string;
  subtitle?: string;
  actionLabel?: string;
  onAction?: () => void;
  headingLevel?: 'h2' | 'h3';
}) {
  const Heading = headingLevel;
  return (
    <div className="flex items-end justify-between gap-4 mb-5">
      <div className="min-w-0">
        <Heading className="text-[22px] sm:text-[26px] font-bold tracking-tight text-[var(--ov-text)] leading-tight ov-balance">
          {title}
        </Heading>
        {subtitle && (
          <p className="mt-1.5 text-[14px] text-[var(--ov-muted)] leading-relaxed max-w-2xl">
            {subtitle}
          </p>
        )}
      </div>
      {actionLabel && onAction && (
        <button
          type="button"
          onClick={onAction}
          className="inline-flex items-center gap-1.5 text-[13px] font-semibold text-[var(--ov-accent)] hover:opacity-80 whitespace-nowrap shrink-0 min-h-[36px] px-1 transition-opacity"
        >
          <span>{actionLabel}</span>
          <ArrowRight size={14} strokeWidth={2.2} />
        </button>
      )}
    </div>
  );
}

export function OneViewFileRow({
  doc,
  onOpen,
  onMenu,
  onToggleFavorite,
  compact = false,
}: {
  doc: DocumentRecord;
  onOpen: () => void;
  onMenu: (e: React.MouseEvent) => void;
  onToggleFavorite?: (e: React.MouseEvent) => void;
  compact?: boolean;
}) {
  const meta = CATEGORY_META[doc.category];
  const extLabel = doc.extension ? doc.extension.toUpperCase() : meta.shortLabel;
  const pageHint =
    doc.readingPosition?.page && doc.readingPosition?.totalPages
      ? `Page ${doc.readingPosition.page} of ${doc.readingPosition.totalPages}`
      : null;

  return (
    <div
      role="button"
      tabIndex={0}
      onClick={onOpen}
      onKeyDown={(e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          onOpen();
        }
      }}
      className={`group ov-card ov-card-interactive flex items-center gap-3.5 w-full rounded-2xl cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--ov-accent)] ${
        compact ? 'px-3.5 py-2.5' : 'px-4 py-3.5'
      }`}
    >
      <div
        className="w-11 h-11 rounded-xl flex items-center justify-center shrink-0 transition-transform duration-200 group-hover:scale-105"
        style={{backgroundColor: meta.bgTint}}
      >
        <CategoryIcon category={doc.category} size={20} />
      </div>

      <div className="min-w-0 flex-1">
        <div className="text-[15px] font-semibold text-[var(--ov-text)] truncate group-hover:text-[var(--ov-accent)] transition-colors">
          {doc.name}
        </div>
        <div className="mt-0.5 flex flex-wrap items-center gap-x-1.5 gap-y-0.5 text-[12px] text-[var(--ov-muted)] tabular-nums">
          <span className="font-mono font-medium text-[var(--ov-text)]/75">{extLabel}</span>
          <span aria-hidden="true">·</span>
          <span>{formatRelativeDate(doc.lastOpenedAt)}</span>
          <span aria-hidden="true">·</span>
          <span>{formatFileSize(doc.sizeBytes)}</span>
          {pageHint && (
            <>
              <span aria-hidden="true">·</span>
              <span>{pageHint}</span>
            </>
          )}
          {doc.capabilityLevel === 0 && (
            <>
              <span aria-hidden="true">·</span>
              <span className="text-[var(--color-ov-warning)]">Preview unavailable</span>
            </>
          )}
        </div>
      </div>

      <div className="flex items-center gap-0.5 shrink-0">
        {onToggleFavorite && (
          <button
            type="button"
            onClick={onToggleFavorite}
            aria-label={doc.isFavorite ? 'Remove from saved' : 'Save document'}
            className={`min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl transition-colors ${
              doc.isFavorite
                ? 'text-[var(--ov-accent)]'
                : 'text-[var(--ov-muted)] sm:opacity-0 sm:group-hover:opacity-100 focus:opacity-100 hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]'
            }`}
          >
            <Star size={17} fill={doc.isFavorite ? 'currentColor' : 'none'} strokeWidth={1.9} />
          </button>
        )}
        <button
          type="button"
          onClick={onMenu}
          aria-label={`Actions for ${doc.name}`}
          className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
        >
          <MoreVertical size={17} />
        </button>
      </div>
    </div>
  );
}

export function OneViewEmptyState({
  icon,
  title,
  description,
  actionLabel,
  onAction,
}: {
  icon: React.ReactNode;
  title: string;
  description: string;
  actionLabel?: string;
  onAction?: () => void;
}) {
  return (
    <div className="ov-card flex flex-col items-center justify-center text-center py-12 px-6 rounded-2xl border-dashed">
      <div className="w-12 h-12 rounded-2xl bg-[var(--ov-accent-soft)] flex items-center justify-center text-[var(--ov-accent)] mb-4">
        {icon}
      </div>
      <h3 className="text-[16px] font-semibold text-[var(--ov-text)]">{title}</h3>
      <p className="mt-1.5 text-[14px] text-[var(--ov-muted)] max-w-md leading-relaxed">
        {description}
      </p>
      {actionLabel && onAction && (
        <button
          type="button"
          onClick={onAction}
          className="mt-5 h-11 px-5 rounded-xl bg-[var(--ov-accent)] text-white text-[14px] font-semibold hover:opacity-92 active:scale-[0.985] transition-all whitespace-nowrap shadow-[var(--ov-shadow-sm)]"
        >
          {actionLabel}
        </button>
      )}
    </div>
  );
}

export function OneViewLoadingIndicator({label = 'Opening document...'}: {label?: string}) {
  return (
    <div className="flex flex-col items-center justify-center h-full min-h-[280px] gap-3 text-[var(--ov-muted)]">
      <Loader2 size={24} className="animate-spin text-[var(--ov-accent)]" />
      <p className="text-[14px]">{label}</p>
    </div>
  );
}

export function OneViewErrorState({
  title,
  message,
  primaryLabel,
  onPrimary,
  secondaryLabel,
  onSecondary,
}: {
  title: string;
  message: string;
  primaryLabel?: string;
  onPrimary?: () => void;
  secondaryLabel?: string;
  onSecondary?: () => void;
}) {
  return (
    <div className="flex flex-col items-center justify-center h-full min-h-[320px] px-6 text-center">
      <div className="w-12 h-12 rounded-2xl bg-[#EF4444]/12 text-[#EF4444] flex items-center justify-center mb-4">
        <AlertCircle size={24} />
      </div>
      <h2 className="text-[19px] font-semibold text-[var(--ov-text)]">{title}</h2>
      <p className="mt-2 text-[14px] text-[var(--ov-muted)] max-w-md leading-relaxed">
        {message}
      </p>
      {(primaryLabel || secondaryLabel) && (
        <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
          {primaryLabel && onPrimary && (
            <button
              type="button"
              onClick={onPrimary}
              className="h-11 px-5 rounded-xl bg-[var(--ov-accent)] text-white text-[14px] font-semibold hover:opacity-90 transition-opacity whitespace-nowrap"
            >
              {primaryLabel}
            </button>
          )}
          {secondaryLabel && onSecondary && (
            <button
              type="button"
              onClick={onSecondary}
              className="h-11 px-5 rounded-xl bg-[var(--ov-elevated)] border border-[var(--ov-divider)] text-[var(--ov-text)] text-[14px] font-medium hover:opacity-90 transition-opacity whitespace-nowrap"
            >
              {secondaryLabel}
            </button>
          )}
        </div>
      )}
    </div>
  );
}

export function OneViewDialog({
  open,
  title,
  onClose,
  children,
}: {
  open: boolean;
  title: string;
  onClose: () => void;
  children: React.ReactNode;
}) {
  if (!open) return null;
  return (
    <div
      className="fixed inset-0 z-50 flex items-end sm:items-center justify-center bg-black/55 backdrop-blur-xs p-0 sm:p-4"
      onClick={onClose}
      role="dialog"
      aria-modal="true"
      aria-label={title}
    >
      <div
        className="w-full sm:max-w-md rounded-t-3xl sm:rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] shadow-[var(--ov-shadow-md)] overflow-hidden"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="flex items-center justify-between px-5 py-4 border-b border-[var(--ov-divider)]">
          <h3 className="text-[16px] font-semibold text-[var(--ov-text)] truncate pr-2">
            {title}
          </h3>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
          >
            <X size={18} />
          </button>
        </div>
        <div className="p-5">{children}</div>
      </div>
    </div>
  );
}
