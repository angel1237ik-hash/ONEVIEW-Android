import React from 'react';
import {
  FileUp,
  FolderOpen,
  Smartphone,
  ShieldCheck,
  UploadCloud,
} from 'lucide-react';
import {FORMAT_REGISTRY} from '../../core/formatRegistry';
import {CATEGORY_META, type DocumentCategory, type DocumentRecord} from '../../core/models';
import {
  CategoryIcon,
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

const ALL_CATEGORIES: DocumentCategory[] = [
  'pdf',
  'word',
  'spreadsheet',
  'presentation',
  'ebook',
  'image',
  'text',
  'archive',
  'web',
  'email',
  'publishing',
];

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
  const savedCount = recentDocs.filter((d) => d.isFavorite).length;
  const activeFormatsCount = FORMAT_REGISTRY.filter((f) => f.level > 0).length;

  const filteredRecent = searchQuery.trim()
    ? recentDocs.filter((d) =>
        d.name.toLowerCase().includes(searchQuery.trim().toLowerCase())
      )
    : recentDocs.slice(0, 6);

  return (
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 pt-10 pb-14 md:pt-14 md:pb-16 space-y-12">
      {/* Editorial Hero Workspace Header */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 lg:gap-10 items-center">
        <div className="lg:col-span-7 space-y-5">
          <h1 className="text-[36px] sm:text-[46px] font-bold tracking-[-0.03em] text-[var(--ov-text)] leading-[1.08] ov-balance">
            Documents, opened cleanly and locally.
          </h1>
          <p className="text-[16px] text-[var(--ov-muted)] leading-relaxed max-w-xl">
            Read PDFs, Markdown notes, CSV tables, images, sandboxed HTML, and ZIP archives right in your browser with zero uploads and instant offline recall.
          </p>

          <div className="flex flex-wrap items-center gap-3 pt-1">
            <button
              type="button"
              onClick={onOpenPicker}
              className="h-12 px-6 rounded-2xl bg-[var(--ov-accent)] text-white text-[15px] font-semibold inline-flex items-center justify-center gap-2 hover:opacity-92 active:scale-[0.985] transition-all shadow-[var(--ov-shadow-sm)] whitespace-nowrap"
            >
              <FileUp size={18} strokeWidth={2.1} />
              <span>Open a file</span>
            </button>

            {showInstallAction && onOpenInstall && (
              <button
                type="button"
                onClick={onOpenInstall}
                className="ov-card ov-card-interactive h-12 px-5 rounded-2xl text-[14px] font-semibold text-[var(--ov-text)] inline-flex items-center gap-2 whitespace-nowrap"
              >
                <Smartphone size={17} className="text-[var(--ov-accent)]" />
                <span>Install app</span>
              </button>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-x-2.5 gap-y-1 text-[13px] text-[var(--ov-muted)] tabular-nums pt-1">
            <span className="inline-flex items-center gap-1.5 text-[var(--ov-text)]/80 font-medium">
              <ShieldCheck size={15} className="text-[var(--color-ov-success)]" />
              On-device only
            </span>
            <span aria-hidden="true">·</span>
            <span>
              {recentDocs.length} {recentDocs.length === 1 ? 'document' : 'documents'}
            </span>
            <span aria-hidden="true">·</span>
            <span>{savedCount} saved</span>
            <span aria-hidden="true">·</span>
            <span>{activeFormatsCount} active format groups</span>
          </div>
        </div>

        {/* Interactive dropzone affordance */}
        <div className="lg:col-span-5">
          <button
            type="button"
            onClick={onOpenPicker}
            className="w-full ov-card ov-card-interactive group rounded-3xl border-dashed border-[var(--ov-divider-strong)] p-7 sm:p-8 text-center flex flex-col items-center justify-center gap-3.5 cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--ov-accent)]"
          >
            <div className="w-14 h-14 rounded-2xl bg-[var(--ov-accent-soft)] text-[var(--ov-accent)] flex items-center justify-center transition-transform duration-200 group-hover:-translate-y-1">
              <UploadCloud size={26} strokeWidth={1.85} />
            </div>
            <div className="space-y-1">
              <div className="text-[16px] font-semibold text-[var(--ov-text)]">
                Drop a file anywhere
              </div>
              <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed max-w-[260px] mx-auto">
                Or click here to browse PDF, TXT, MD, CSV, JSON, HTML, images, and ZIP archives.
              </p>
            </div>
            <div className="text-[12px] font-mono text-[var(--ov-muted)] pt-1">
              PDF · MD · CSV · JSON · PNG · ZIP
            </div>
          </button>
        </div>
      </div>

      {/* Quick Search */}
      <div className="max-w-2xl">
        <OneViewSearchBar
          value={searchQuery}
          onChange={onSearchChange}
          placeholder="Search recent documents by name..."
        />
      </div>

      {/* All Document Categories — responsive wrap grid (no horizontal slider!) */}
      <div className="space-y-4">
        <div className="flex items-end justify-between gap-4">
          <div>
            <h2 className="text-[19px] font-bold tracking-tight text-[var(--ov-text)]">
              Browse by category
            </h2>
            <p className="text-[13px] text-[var(--ov-muted)] mt-0.5">
              Select a category to filter your library below.
            </p>
          </div>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-6 gap-3">
          {ALL_CATEGORIES.map((cat) => {
            const meta = CATEGORY_META[cat];
            const count = recentDocs.filter((d) => d.category === cat).length;
            return (
              <button
                key={cat}
                type="button"
                onClick={() => onSelectCategory(cat)}
                className="ov-card ov-card-interactive group flex flex-col items-start justify-between gap-3 p-4 rounded-2xl text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--ov-accent)]"
              >
                <span
                  className="w-10 h-10 rounded-xl flex items-center justify-center transition-transform duration-200 group-hover:scale-105"
                  style={{backgroundColor: meta.bgTint}}
                >
                  <CategoryIcon category={cat} size={20} />
                </span>
                <div className="min-w-0 w-full">
                  <div className="text-[14px] font-semibold text-[var(--ov-text)] truncate">
                    {meta.label}
                  </div>
                  <div className="text-[12px] text-[var(--ov-muted)] tabular-nums mt-0.5">
                    {count} {count === 1 ? 'file' : 'files'}
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </div>

      {/* Recent documents */}
      <div>
        <OneViewSectionHeader
          title={searchQuery.trim() ? 'Search results' : 'Recent activity'}
          subtitle={
            searchQuery.trim()
              ? `Showing matches for "${searchQuery.trim()}".`
              : 'Your most recently opened local files.'
          }
          actionLabel={recentDocs.length > 0 ? 'Jump to library' : undefined}
          onAction={recentDocs.length > 0 ? onViewAllFiles : undefined}
        />

        {filteredRecent.length === 0 ? (
          <OneViewEmptyState
            icon={<FolderOpen size={22} />}
            title={searchQuery.trim() ? 'No matching documents' : 'No recent documents yet'}
            description={
              searchQuery.trim()
                ? 'Try a different file name or open another document from your device.'
                : 'Open a PDF, text file, Markdown note, CSV, JSON, image, HTML, or ZIP archive — or drop a file anywhere on this page.'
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
      </div>
    </div>
  );
}
