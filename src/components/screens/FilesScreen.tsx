import React, {useMemo, useState} from 'react';
import {LayoutGrid, List, FileUp, FolderOpen, MoreVertical, Star} from 'lucide-react';
import {
  CATEGORY_META,
  type DocumentCategory,
  type DocumentRecord,
  type SortField,
  type ViewMode,
} from '../../core/models';
import {formatFileSize, formatRelativeDate} from '../../core/formatters';
import {
  CategoryIcon,
  OneViewEmptyState,
  OneViewFileRow,
  OneViewSearchBar,
  OneViewSectionHeader,
} from '../ui/OneViewUi';

type Props = {
  docs: DocumentRecord[];
  activeCategory: DocumentCategory | 'all';
  onCategoryChange: (cat: DocumentCategory | 'all') => void;
  defaultViewMode: ViewMode;
  onOpenPicker: () => void;
  onOpenDoc: (doc: DocumentRecord) => void;
  onDocMenu: (doc: DocumentRecord, e: React.MouseEvent) => void;
  onToggleFavorite: (doc: DocumentRecord, e: React.MouseEvent) => void;
};

const FILTER_OPTIONS: Array<{id: DocumentCategory | 'all'; label: string}> = [
  {id: 'all', label: 'All'},
  {id: 'pdf', label: 'PDF'},
  {id: 'word', label: 'Docs'},
  {id: 'spreadsheet', label: 'Sheets'},
  {id: 'presentation', label: 'Slides'},
  {id: 'ebook', label: 'Books'},
  {id: 'image', label: 'Images'},
  {id: 'text', label: 'Text'},
  {id: 'archive', label: 'Archives'},
  {id: 'web', label: 'Web'},
  {id: 'email', label: 'Email'},
  {id: 'publishing', label: 'Publishing'},
  {id: 'other', label: 'Other'},
];

export function FilesScreen({
  docs,
  activeCategory,
  onCategoryChange,
  defaultViewMode,
  onOpenPicker,
  onOpenDoc,
  onDocMenu,
  onToggleFavorite,
}: Props) {
  const [query, setQuery] = useState('');
  const [sortBy, setSortBy] = useState<SortField>('date');
  const [viewMode, setViewMode] = useState<ViewMode>(defaultViewMode);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    const filtered = docs.filter((d) => {
      if (activeCategory !== 'all' && d.category !== activeCategory) return false;
      if (q && !d.name.toLowerCase().includes(q) && !d.extension.toLowerCase().includes(q)) {
        return false;
      }
      return true;
    });
    return [...filtered].sort((a, b) => {
      switch (sortBy) {
        case 'name':
          return a.name.localeCompare(b.name);
        case 'size':
          return b.sizeBytes - a.sizeBytes;
        case 'type':
          return a.category.localeCompare(b.category) || a.name.localeCompare(b.name);
        default:
          return b.lastOpenedAt - a.lastOpenedAt;
      }
    });
  }, [docs, activeCategory, query, sortBy]);

  return (
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-12 md:py-14 space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <OneViewSectionHeader
          title="All files"
          subtitle={`${visible.length} of ${docs.length} local ${
            docs.length === 1 ? 'document' : 'documents'
          } shown.`}
        />
        <button
          type="button"
          onClick={onOpenPicker}
          className="h-10 px-4 rounded-xl bg-[var(--ov-accent)] text-white text-[13px] font-semibold inline-flex items-center justify-center gap-2 whitespace-nowrap shrink-0 hover:opacity-92 active:scale-[0.985] transition-all self-start sm:self-auto mb-5"
        >
          <FileUp size={16} />
          <span>Add file</span>
        </button>
      </div>

      {/* Search + Sort + View Mode row */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
        <div className="flex-1">
          <OneViewSearchBar
            value={query}
            onChange={setQuery}
            placeholder="Filter opened files by name or extension..."
          />
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <select
            aria-label="Sort files"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as SortField)}
            className="h-12 px-3.5 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] text-[13px] font-medium text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)] shadow-[var(--ov-shadow-sm)]"
          >
            <option value="date">Sort: Date</option>
            <option value="name">Sort: Name</option>
            <option value="size">Sort: Size</option>
            <option value="type">Sort: Type</option>
          </select>

          <div className="flex items-center p-1 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] shadow-[var(--ov-shadow-sm)] h-12">
            <button
              type="button"
              aria-label="List view"
              aria-pressed={viewMode === 'list'}
              onClick={() => setViewMode('list')}
              className={`min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl transition-colors ${
                viewMode === 'list'
                  ? 'bg-[var(--ov-accent-soft)] text-[var(--ov-accent)]'
                  : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
              }`}
            >
              <List size={17} />
            </button>
            <button
              type="button"
              aria-label="Grid view"
              aria-pressed={viewMode === 'grid'}
              onClick={() => setViewMode('grid')}
              className={`min-h-[38px] min-w-[38px] flex items-center justify-center rounded-xl transition-colors ${
                viewMode === 'grid'
                  ? 'bg-[var(--ov-accent-soft)] text-[var(--ov-accent)]'
                  : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
              }`}
            >
              <LayoutGrid size={17} />
            </button>
          </div>
        </div>
      </div>

      {/* Wrapped interactive category filters — zero horizontal slider */}
      <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Filter by category">
        {FILTER_OPTIONS.map((opt) => {
          const active = activeCategory === opt.id;
          return (
            <button
              key={opt.id}
              type="button"
              onClick={() => onCategoryChange(opt.id)}
              aria-pressed={active}
              className={`h-9 px-3.5 rounded-xl text-[13px] font-medium whitespace-nowrap transition-all border ${
                active
                  ? 'bg-[var(--ov-accent)] text-white border-transparent shadow-[var(--ov-shadow-sm)]'
                  : 'bg-[var(--ov-surface)] text-[var(--ov-muted)] border-[var(--ov-divider)] hover:text-[var(--ov-text)] hover:border-[var(--ov-divider-strong)]'
              }`}
            >
              {opt.label}
            </button>
          );
        })}
      </div>

      {visible.length === 0 ? (
        <OneViewEmptyState
          icon={<FolderOpen size={22} />}
          title="No files in this view"
          description={
            docs.length === 0
              ? 'Select a local file using the picker or drag and drop documents onto ONEVIEW.'
              : 'No opened documents match the active filter or search query.'
          }
          actionLabel={activeCategory !== 'all' || query.trim() ? 'Reset filters' : 'Open a file'}
          onAction={
            activeCategory !== 'all' || query.trim()
              ? () => {
                  onCategoryChange('all');
                  setQuery('');
                }
              : onOpenPicker
          }
        />
      ) : viewMode === 'list' ? (
        <div className="space-y-2.5">
          {visible.map((doc) => (
            <OneViewFileRow
              key={doc.id}
              doc={doc}
              onOpen={() => onOpenDoc(doc)}
              onMenu={(e) => onDocMenu(doc, e)}
              onToggleFavorite={(e) => onToggleFavorite(doc, e)}
            />
          ))}
        </div>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
          {visible.map((doc) => {
            const meta = CATEGORY_META[doc.category];
            return (
              <div
                key={doc.id}
                role="button"
                tabIndex={0}
                onClick={() => onOpenDoc(doc)}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') {
                    e.preventDefault();
                    onOpenDoc(doc);
                  }
                }}
                className="ov-card ov-card-interactive group flex flex-col p-4 rounded-2xl cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--ov-accent)]"
              >
                <div className="flex items-start justify-between gap-2 mb-4">
                  <div
                    className="w-11 h-11 rounded-xl flex items-center justify-center transition-transform duration-200 group-hover:scale-105"
                    style={{backgroundColor: meta.bgTint}}
                  >
                    <CategoryIcon category={doc.category} size={21} />
                  </div>
                  <div className="flex items-center">
                    <button
                      type="button"
                      onClick={(e) => onToggleFavorite(doc, e)}
                      aria-label={doc.isFavorite ? 'Remove from saved' : 'Save document'}
                      className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl transition-colors ${
                        doc.isFavorite
                          ? 'text-[var(--ov-accent)]'
                          : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]'
                      }`}
                    >
                      <Star size={16} fill={doc.isFavorite ? 'currentColor' : 'none'} />
                    </button>
                    <button
                      type="button"
                      onClick={(e) => onDocMenu(doc, e)}
                      aria-label={`Actions for ${doc.name}`}
                      className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
                    >
                      <MoreVertical size={16} />
                    </button>
                  </div>
                </div>
                <div className="text-[14px] font-semibold text-[var(--ov-text)] truncate group-hover:text-[var(--ov-accent)] transition-colors">
                  {doc.name}
                </div>
                <div className="mt-1.5 text-[12px] text-[var(--ov-muted)] tabular-nums truncate">
                  <span className="font-mono">{doc.extension.toUpperCase() || meta.shortLabel}</span>
                  {' · '}
                  {formatFileSize(doc.sizeBytes)}
                </div>
                <div className="mt-0.5 text-[12px] text-[var(--ov-muted)]">
                  {formatRelativeDate(doc.lastOpenedAt)}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
