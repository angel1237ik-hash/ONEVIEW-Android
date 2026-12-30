import React, {useState} from 'react';
import {
  FileUp,
  MoreHorizontal,
  FolderOpen,
  Smartphone,
} from 'lucide-react';
import {CATEGORY_META, type DocumentCategory, type DocumentRecord} from '../../core/models';
import {
  CategoryIcon,
  OneViewDialog,
  OneViewEmptyState,
  OneViewFileRow,
  OneViewSearchBar,
  OneViewSectionHeader,
} from '../ui/OneViewUi';

type Props = {
  recentDocs: DocumentRecord[];
  searchQuery: string;
  onSearchChange: (q: string) => void;
  onOpenPicker: () => void;
  onSelectCategory: (cat: DocumentCategory) => void;
  onOpenDoc: (doc: DocumentRecord) => void;
  onDocMenu: (doc: DocumentRecord, e: React.MouseEvent) => void;
  onToggleFavorite: (doc: DocumentRecord, e: React.MouseEvent) => void;
  onViewAllFiles: () => void;
  showInstallAction?: boolean;
  onOpenInstall?: () => void;
};

const PRIMARY_CATEGORIES: DocumentCategory[] = [
  'pdf',
  'word',
  'spreadsheet',
  'presentation',
  'ebook',
  'image',
  'text',
];

const MORE_CATEGORIES: DocumentCategory[] = ['archive', 'email', 'web', 'publishing'];

export function HomeScreen({
  recentDocs,
  searchQuery,
  onSearchChange,
  onOpenPicker,
  onSelectCategory,
  onOpenDoc,
  onDocMenu,
  onToggleFavorite,
  onViewAllFiles,
  showInstallAction = false,
  onOpenInstall,
}: Props) {
  const [moreOpen, setMoreOpen] = useState(false);

  const filteredRecent = searchQuery.trim()
    ? recentDocs.filter((d) =>
        d.name.toLowerCase().includes(searchQuery.trim().toLowerCase())
      )
    : recentDocs.slice(0, 6);

  return (
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-7">
      {/* Header */}
      <header className="flex items-start justify-between gap-4">
        <div className="space-y-0.5">
          <p className="text-[12px] font-semibold text-[var(--ov-muted)] tracking-wide">
            ONEVIEW
          </p>
          <h1 className="text-[29px] sm:text-[34px] font-bold tracking-tight text-[var(--ov-text)] leading-tight">
            Documents.
          </h1>
        </div>
        {showInstallAction && onOpenInstall && (
          <button
            type="button"
            onClick={onOpenInstall}
            className="h-10 px-3.5 rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] text-[13px] font-medium text-[var(--ov-text)] inline-flex items-center gap-2 hover:bg-[var(--ov-elevated)] transition-colors whitespace-nowrap shrink-0 mt-1"
          >
            <Smartphone size={16} className="text-[var(--ov-accent)]" />
            <span>Install app</span>
          </button>
        )}
      </header>

      {/* Search + primary Open action */}
      <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
        <div className="flex-1">
          <OneViewSearchBar
            value={searchQuery}
            onChange={onSearchChange}
            placeholder="Search documents..."
          />
        </div>
        <button
          type="button"
          onClick={onOpenPicker}
          className="h-12 px-6 rounded-2xl bg-[var(--ov-accent)] text-white text-[15px] font-semibold inline-flex items-center justify-center gap-2 hover:opacity-92 active:scale-[0.99] transition-all whitespace-nowrap shrink-0"
        >
          <FileUp size={18} strokeWidth={2.1} />
          <span>Open a file</span>
        </button>
      </div>

      {/* Document categories: horizontal scroll on phones, 8-column row on tablet/desktop */}
      <section aria-label="Document categories" className="space-y-2.5">
        <h2 className="text-[14px] font-semibold text-[var(--ov-muted)] px-0.5">
          Categories
        </h2>
        <div className="flex sm:grid sm:grid-cols-8 gap-2.5 sm:gap-3 overflow-x-auto pb-1 -mx-5 px-5 sm:mx-0 sm:px-0 sm:overflow-visible">
          {PRIMARY_CATEGORIES.map((cat) => {
            const meta = CATEGORY_META[cat];
            return (
              <button
                key={cat}
                type="button"
                onClick={() => onSelectCategory(cat)}
                className="flex flex-col items-center justify-center gap-2 py-3 px-2 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] hover:bg-[var(--ov-elevated)] transition-colors min-h-[78px] min-w-[74px] sm:min-w-0 shrink-0"
              >
                <span
                  className="w-10 h-10 rounded-xl flex items-center justify-center"
                  style={{backgroundColor: meta.bgTint}}
                >
                  <CategoryIcon category={cat} size={20} />
                </span>
                <span className="text-[12px] font-medium text-[var(--ov-text)] whitespace-nowrap">
                  {meta.label}
                </span>
              </button>
            );
          })}

          <button
            type="button"
            onClick={() => setMoreOpen(true)}
            className="flex flex-col items-center justify-center gap-2 py-3 px-2 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] hover:bg-[var(--ov-elevated)] transition-colors min-h-[78px] min-w-[74px] sm:min-w-0 shrink-0"
          >
            <span className="w-10 h-10 rounded-xl flex items-center justify-center bg-[var(--ov-elevated)] text-[var(--ov-muted)]">
              <MoreHorizontal size={20} />
            </span>
            <span className="text-[12px] font-medium text-[var(--ov-text)] whitespace-nowrap">
              More
            </span>
          </button>
        </div>
      </section>

      {/* Recent documents */}
      <section aria-label="Recent documents">
        <OneViewSectionHeader
          title={searchQuery.trim() ? 'Search results' : 'Recent'}
          actionLabel={recentDocs.length > 0 ? 'See all' : undefined}
          onAction={recentDocs.length > 0 ? onViewAllFiles : undefined}
        />

        {filteredRecent.length === 0 ? (
          <OneViewEmptyState
            icon={<FolderOpen size={22} />}
            title={searchQuery.trim() ? 'No matching documents' : 'No recent documents yet'}
            description={
              searchQuery.trim()
                ? 'Try a different file name or open another document from your device.'
                : 'Open a PDF, text file, Markdown note, CSV, JSON, image, HTML, or ZIP archive — or drop a file anywhere here.'
            }
            actionLabel={searchQuery.trim() ? undefined : 'Open a file'}
            onAction={searchQuery.trim() ? undefined : onOpenPicker}
          />
        ) : (
          <div className="space-y-2.5">
            {filteredRecent.map((doc) => (
              <OneViewFileRow
                key={doc.id}
                doc={doc}
                onOpen={() => onOpenDoc(doc)}
                onMenu={(e) => onDocMenu(doc, e)}
                onToggleFavorite={(e) => onToggleFavorite(doc, e)}
              />
            ))}
          </div>
        )}
      </section>

      <OneViewDialog open={moreOpen} title="More categories" onClose={() => setMoreOpen(false)}>
        <div className="grid grid-cols-2 gap-2.5">
          {MORE_CATEGORIES.map((cat) => {
            const meta = CATEGORY_META[cat];
            return (
              <button
                key={cat}
                type="button"
                onClick={() => {
                  setMoreOpen(false);
                  onSelectCategory(cat);
                }}
                className="flex items-center gap-3 p-3.5 rounded-2xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] hover:bg-[var(--ov-elevated)] transition-colors text-left"
              >
                <span
                  className="w-10 h-10 rounded-xl flex items-center justify-center shrink-0"
                  style={{backgroundColor: meta.bgTint}}
                >
                  <CategoryIcon category={cat} size={19} />
                </span>
                <span className="text-[14px] font-medium text-[var(--ov-text)]">
                  {meta.label}
                </span>
              </button>
            );
          })}
        </div>
      </OneViewDialog>
    </div>
  );
}
