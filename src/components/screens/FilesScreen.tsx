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
  {id: 'other', label: 'More'},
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
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-5">
      <header className="flex items-center justify-between gap-4">
        <h1 className="text-[26px] font-bold tracking-tight text-[var(--ov-text)]">Files</h1>
        <button
          type="button"
          onClick={onOpenPicker}
          className="h-10 px-4 rounded-xl bg-[var(--ov-accent)] text-white text-[13px] font-medium inline-flex items-center gap-2 whitespace-nowrap shrink-0 hover:opacity-90"
        >
          <FileUp size={16} />
          <span>Open</span>
        </button>
      </header>

      <OneViewSearchBar
        value={query}
        onChange={setQuery}
        placeholder="Search opened files..."
      />

      {/* Interactive filter & view controls */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
          {FILTER_OPTIONS.map((opt) => (
            <button
              key={opt.id}
              type="button"
              onClick={() => onCategoryChange(opt.id)}
              className={`h-9 px-3.5 rounded-xl text-[13px] font-medium whitespace-nowrap shrink-0 transition-colors border ${
                activeCategory === opt.id
                  ? 'bg-[var(--ov-accent)] text-white border-transparent'
                  : 'bg-[var(--ov-surface)] text-[var(--ov-muted)] border-[var(--ov-divider)] hover:text-[var(--ov-text)]'
              }`}
            >
              {opt.label}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          <select
            aria-label="Sort files"
            value={sortBy}
            onChange={(e) => setSortBy(e.target.value as SortField)}
            className="h-9 px-3 rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] text-[13px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
          >
            <option value="date">Date</option>
            <option value="name">Name</option>
            <option value="size">Size</option>
            <option value="type">Type</option>
          </select>

          <div className="flex items-center p-0.5 rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)]">
            <button
              type="button"
              aria-label="List view"
              onClick={() => setViewMode('list')}
              className={`min-h-[34px] min-w-[34px] flex items-center justify-center rounded-lg ${
                viewMode === 'list'
                  ? 'bg-[var(--ov-elevated)] text-[var(--ov-text)]'
                  : 'text-[var(--ov-muted)]'
              }`}
            >
              <List size={16} />
            </button>
            <button
              type="button"
              aria-label="Grid view"
              onClick={() => setViewMode('grid')}
              className={`min-h-[34px] min-w-[34px] flex items-center justify-center rounded-lg ${
                viewMode === 'grid'
                  ? 'bg-[var(--ov-elevated)] text-[var(--ov-text)]'
                  : 'text-[var(--ov-muted)]'
              }`}
            >
              <LayoutGrid size={16} />
            </button>
          </div>
        </div>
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
          actionLabel="Open a file"
          onAction={onOpenPicker}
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
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-3">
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
                className="flex flex-col p-4 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] hover:bg-[var(--ov-elevated)] transition-colors cursor-pointer"
              >
                <div className="flex items-start justify-between gap-2 mb-4">
                  <div
                    className="w-11 h-11 rounded-xl flex items-center justify-center"
                    style={{backgroundColor: meta.bgTint}}
                  >
                    <CategoryIcon category={doc.category} size={22} />
                  </div>
                  <div className="flex items-center">
                    <button
                      type="button"
                      onClick={(e) => onToggleFavorite(doc, e)}
                      aria-label={doc.isFavorite ? 'Remove from saved' : 'Save document'}
                      className={`min-h-[34px] min-w-[34px] flex items-center justify-center rounded-lg ${
                        doc.isFavorite ? 'text-[var(--ov-accent)]' : 'text-[var(--ov-muted)]'
                      }`}
                    >
                      <Star size={15} fill={doc.isFavorite ? 'currentColor' : 'none'} />
                    </button>
                    <button
                      type="button"
                      onClick={(e) => onDocMenu(doc, e)}
                      aria-label={`Actions for ${doc.name}`}
                      className="min-h-[34px] min-w-[34px] flex items-center justify-center rounded-lg text-[var(--ov-muted)]"
                    >
                      <MoreVertical size={15} />
                    </button>
                  </div>
                </div>
                <div className="text-[14px] font-medium text-[var(--ov-text)] truncate">
                  {doc.name}
                </div>
                <div className="mt-1 text-[12px] text-[var(--ov-muted)] tabular-nums truncate">
                  {doc.extension.toUpperCase() || meta.shortLabel} · {formatFileSize(doc.sizeBytes)}
                </div>
                <div className="mt-0.5 text-[11px] text-[var(--ov-muted)]">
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
