/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, {useCallback, useEffect, useRef, useState} from 'react';
import {
  FileUp,
  Download,
  Trash2,
  ExternalLink,
  Info,
  Star,
  ArrowUp,
} from 'lucide-react';
import {ACCEPT_ATTRIBUTE} from './core/formatRegistry';
import {detectDocument} from './core/documentDetector';
import {buildDocumentId, formatFileSize} from './core/formatters';
import {
  clearAllDocuments,
  clearCachedBlobsOnly,
  deleteDocumentRecord,
  loadAllDocumentRecords,
  loadDocumentBlob,
  loadPreferences,
  persistDocumentRecord,
  savePreferences,
} from './core/localStore';
import type {
  AppPreferences,
  DocumentCategory,
  DocumentRecord,
} from './core/models';
import {OneViewDialog, OneViewMark} from './components/ui/OneViewUi';
import {HomeScreen} from './components/screens/HomeScreen';
import {FilesScreen} from './components/screens/FilesScreen';
import {SavedScreen} from './components/screens/SavedScreen';
import {SettingsScreen} from './components/screens/SettingsScreen';
import {DocumentViewerShell} from './components/viewer/DocumentViewerShell';
import {InstallAppModal, OfflineIndicator} from './components/ui/InstallAppModal';
import {usePWAInstall} from './hooks/usePWAInstall';

type SectionId = 'home' | 'files' | 'saved' | 'settings' | 'formats' | 'android';

const SECTION_LINKS: Array<{id: SectionId; label: string}> = [
  {id: 'home', label: 'Home'},
  {id: 'files', label: 'Files'},
  {id: 'saved', label: 'Saved'},
  {id: 'settings', label: 'Settings'},
  {id: 'formats', label: 'Formats'},
  {id: 'android', label: 'Android'},
];

export default function App() {
  const [prefs, setPrefs] = useState<AppPreferences>(() => loadPreferences());
  const [activeSection, setActiveSection] = useState<SectionId>('home');
  const [filesCategory, setFilesCategory] = useState<DocumentCategory | 'all'>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [docs, setDocs] = useState<DocumentRecord[]>([]);
  const [activeDoc, setActiveDoc] = useState<DocumentRecord | null>(null);
  const [activeBlob, setActiveBlob] = useState<Blob | null>(null);
  const [menuDoc, setMenuDoc] = useState<DocumentRecord | null>(null);
  const [detailsDoc, setDetailsDoc] = useState<DocumentRecord | null>(null);
  const [installOpen, setInstallOpen] = useState(false);
  const [dragActive, setDragActive] = useState(false);
  const pwa = usePWAInstall();

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const liveBlobsRef = useRef<Map<string, Blob>>(new Map());

  // Apply theme, accent, and text scale cleanly to documentElement
  useEffect(() => {
    const root = document.documentElement;
    const apply = () => {
      const systemDark = window.matchMedia('(prefers-color-scheme: dark)').matches;
      const useDark = prefs.theme === 'dark' || (prefs.theme === 'system' && systemDark);
      root.classList.toggle('dark', useDark);
      root.classList.toggle('accent-violet', prefs.accent === 'violet');
      root.classList.remove('ov-text-compact', 'ov-text-default', 'ov-text-large');
      root.classList.add(`ov-text-${prefs.textScale}`);
    };
    apply();
    savePreferences(prefs);
    if (prefs.theme === 'system') {
      const mq = window.matchMedia('(prefers-color-scheme: dark)');
      mq.addEventListener('change', apply);
      return () => mq.removeEventListener('change', apply);
    }
    return undefined;
  }, [prefs]);

  // Load persisted recent documents from IndexedDB
  useEffect(() => {
    void loadAllDocumentRecords().then(setDocs);
  }, []);

  // Scroll-spy for optional top bar anchor highlight (all sections remain visible on vertical scroll)
  useEffect(() => {
    if (activeDoc) return undefined;
    const elements = SECTION_LINKS.map((s) => document.getElementById(s.id)).filter(
      (el): el is HTMLElement => el !== null
    );
    if (elements.length === 0) return undefined;

    const observer = new IntersectionObserver(
      (entries) => {
        const visible = entries
          .filter((entry) => entry.isIntersecting)
          .sort((a, b) => a.boundingClientRect.top - b.boundingClientRect.top);
        if (visible.length > 0) {
          setActiveSection(visible[0].target.id as SectionId);
        }
      },
      {rootMargin: '-88px 0px -55% 0px', threshold: 0.05}
    );

    elements.forEach((el) => observer.observe(el));
    return () => observer.disconnect();
  }, [activeDoc]);

  const scrollToSection = useCallback((id: SectionId) => {
    const el = document.getElementById(id);
    if (el) {
      el.scrollIntoView({behavior: 'smooth', block: 'start'});
    }
  }, []);

  const openIncomingFile = useCallback(
    async (file: File, source: DocumentRecord['source']) => {
      const detection = await detectDocument(file);
      const id = buildDocumentId(file.name, file.size, file.lastModified);
      const existing = docs.find((d) => d.id === id);
      const now = Date.now();
      const record: DocumentRecord = {
        id,
        name: file.name,
        extension: detection.extension,
        mimeType: detection.declaredMime,
        detectedMimeType: detection.detectedMime,
        signatureLabel: detection.signatureLabel,
        formatId: detection.format?.id ?? 'unknown',
        category: detection.category,
        engine: detection.engine,
        capabilityLevel: detection.capabilityLevel,
        sizeBytes: file.size,
        lastOpenedAt: now,
        addedAt: existing?.addedAt ?? now,
        source,
        isFavorite: existing?.isFavorite ?? false,
        hasLocalBlob: existing?.hasLocalBlob ?? false,
        readingPosition: prefs.rememberReadingPosition ? existing?.readingPosition : undefined,
        readOnly: true,
      };

      liveBlobsRef.current.set(id, file);
      const blobSaved = await persistDocumentRecord(record, file);
      const savedRecord = {...record, hasLocalBlob: blobSaved};

      setDocs((prev) => {
        const rest = prev.filter((d) => d.id !== id);
        return [savedRecord, ...rest];
      });
      setActiveDoc(savedRecord);
      setActiveBlob(file);
    },
    [docs, prefs.rememberReadingPosition]
  );

  // Support external file launch via File Handling API when available
  useEffect(() => {
    const win = window as unknown as {
      launchQueue?: {
        setConsumer: (cb: (params: {files: Array<{getFile: () => Promise<File>}>}) => void) => void;
      };
    };
    if (win.launchQueue?.setConsumer) {
      win.launchQueue.setConsumer(async (params) => {
        if (params.files && params.files.length > 0) {
          const file = await params.files[0].getFile();
          await openIncomingFile(file, 'external_intent');
        }
      });
    }
  }, [openIncomingFile]);

  const openDocumentRecord = useCallback(async (doc: DocumentRecord) => {
    let blob = liveBlobsRef.current.get(doc.id) ?? null;
    if (!blob && doc.hasLocalBlob) {
      blob = await loadDocumentBlob(doc.id);
      if (blob) liveBlobsRef.current.set(doc.id, blob);
    }
    const updated: DocumentRecord = {...doc, lastOpenedAt: Date.now()};
    await persistDocumentRecord(updated);
    setDocs((prev) => {
      const rest = prev.filter((d) => d.id !== doc.id);
      return [updated, ...rest];
    });
    setActiveDoc(updated);
    setActiveBlob(blob);
  }, []);

  const triggerFilePicker = useCallback(() => {
    fileInputRef.current?.click();
  }, []);

  const handleFileInput = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (!files || files.length === 0) return;
    await openIncomingFile(files[0], 'picker');
    e.target.value = '';
  };

  const handleToggleFavorite = useCallback(
    async (doc: DocumentRecord, e?: React.MouseEvent) => {
      e?.stopPropagation();
      const updated = {...doc, isFavorite: !doc.isFavorite};
      await persistDocumentRecord(updated);
      setDocs((prev) => prev.map((d) => (d.id === doc.id ? updated : d)));
      setActiveDoc((cur) => (cur?.id === doc.id ? updated : cur));
    },
    []
  );

  const handleDownloadDoc = useCallback(async (doc: DocumentRecord) => {
    let blob = liveBlobsRef.current.get(doc.id) ?? null;
    if (!blob && doc.hasLocalBlob) blob = await loadDocumentBlob(doc.id);
    if (!blob) return;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = doc.name;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  }, []);

  const handleRemoveDoc = useCallback(async (doc: DocumentRecord) => {
    liveBlobsRef.current.delete(doc.id);
    await deleteDocumentRecord(doc.id);
    setDocs((prev) => prev.filter((d) => d.id !== doc.id));
    setActiveDoc((cur) => (cur?.id === doc.id ? null : cur));
  }, []);

  const handlePositionChange = useCallback(
    (page: number, totalPages: number, zoom: number) => {
      if (!prefs.rememberReadingPosition || !activeDoc) return;
      const curPos = activeDoc.readingPosition;
      if (curPos?.page === page && curPos?.totalPages === totalPages && curPos?.zoom === zoom) {
        return;
      }
      const updated: DocumentRecord = {
        ...activeDoc,
        readingPosition: {page, totalPages, zoom},
      };
      void persistDocumentRecord(updated);
      setActiveDoc(updated);
      setDocs((prev) => prev.map((d) => (d.id === updated.id ? updated : d)));
    },
    [activeDoc, prefs.rememberReadingPosition]
  );

  // Global drag-and-drop external opening
  const onDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    if (!dragActive) setDragActive(true);
  };
  const onDragLeave = (e: React.DragEvent) => {
    if (e.currentTarget === e.target) setDragActive(false);
  };
  const onDrop = async (e: React.DragEvent) => {
    e.preventDefault();
    setDragActive(false);
    const file = e.dataTransfer.files?.[0];
    if (file) await openIncomingFile(file, 'drop');
  };

  return (
    <div
      className="min-h-screen w-full flex flex-col bg-[var(--ov-bg)] text-[var(--ov-text)]"
      onDragOver={onDragOver}
      onDragLeave={onDragLeave}
      onDrop={(e) => void onDrop(e)}
    >
      <input
        ref={fileInputRef}
        type="file"
        accept={ACCEPT_ATTRIBUTE}
        onChange={(e) => void handleFileInput(e)}
        className="hidden"
      />

      {dragActive && (
        <div className="fixed inset-0 z-50 bg-[var(--ov-bg)]/92 backdrop-blur-sm border-2 border-dashed border-[var(--ov-accent)] flex items-center justify-center p-6 pointer-events-none">
          <div className="text-center space-y-1.5">
            <p className="text-[22px] font-bold tracking-tight text-[var(--ov-text)]">
              Drop document to open in ONEVIEW
            </p>
            <p className="text-[14px] text-[var(--ov-muted)]">
              Processed locally on your device — zero uploads.
            </p>
          </div>
        </div>
      )}

      {activeDoc ? (
        <div className="fixed inset-0 z-40 flex flex-col bg-[var(--ov-bg)]">
          <DocumentViewerShell
            record={activeDoc}
            blob={activeBlob}
            onBack={() => {
              setActiveDoc(null);
              setActiveBlob(null);
            }}
            onToggleFavorite={() => void handleToggleFavorite(activeDoc)}
            onDownload={() => void handleDownloadDoc(activeDoc)}
            onPickReplacement={triggerFilePicker}
            onPositionChange={handlePositionChange}
          />
        </div>
      ) : (
        <>
          {/* Compact 3-zone sticky top bar (optional jump links — all sections flow vertically) */}
          <header className="sticky top-0 z-30 h-14 md:h-16 bg-[var(--ov-surface-glass)] backdrop-blur-md border-b border-[var(--ov-divider)]">
            <div className="max-w-5xl mx-auto h-full px-5 sm:px-6 lg:px-8 flex items-center justify-between gap-4 md:gap-8">
              <a
                href="#home"
                onClick={(e) => {
                  e.preventDefault();
                  scrollToSection('home');
                }}
                className="inline-flex items-center gap-2.5 shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[var(--ov-accent)] rounded-xl"
              >
                <OneViewMark size={28} />
                <span className="text-[16px] font-bold tracking-tight text-[var(--ov-text)] whitespace-nowrap">
                  ONEVIEW
                </span>
              </a>

              <nav
                aria-label="Section shortcuts"
                className="hidden md:flex items-center gap-1 lg:gap-2"
              >
                {SECTION_LINKS.map((link) => {
                  const isActive = activeSection === link.id;
                  return (
                    <a
                      key={link.id}
                      href={`#${link.id}`}
                      onClick={(e) => {
                        e.preventDefault();
                        scrollToSection(link.id);
                      }}
                      className={`px-3 py-1.5 rounded-xl text-[13px] font-medium whitespace-nowrap transition-colors ${
                        isActive
                          ? 'bg-[var(--ov-accent-soft)] text-[var(--ov-accent)]'
                          : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]/70'
                      }`}
                    >
                      {link.label}
                    </a>
                  );
                })}
              </nav>

              <button
                type="button"
                onClick={triggerFilePicker}
                className="h-9 md:h-10 px-3.5 md:px-4 rounded-xl bg-[var(--ov-accent)] text-white text-[13px] font-semibold inline-flex items-center gap-1.5 hover:opacity-92 active:scale-[0.985] transition-all whitespace-nowrap shrink-0"
              >
                <FileUp size={15} strokeWidth={2.2} />
                <span>Open a file</span>
              </button>
            </div>
          </header>

          {/* Continuous vertical flow — every page and section accessible simply by scrolling */}
          <main className="flex-1 w-full">
            <section id="home" aria-label="Workspace overview" className="ov-hero-ambient">
              <HomeScreen
                recentDocs={docs}
                searchQuery={searchQuery}
                onSearchChange={setSearchQuery}
                onOpenPicker={triggerFilePicker}
                onSelectCategory={(cat) => {
                  setFilesCategory(cat);
                  scrollToSection('files');
                }}
                onOpenDoc={(d) => void openDocumentRecord(d)}
                onDocMenu={(d, e) => {
                  e.stopPropagation();
                  setMenuDoc(d);
                }}
                onToggleFavorite={(d, e) => void handleToggleFavorite(d, e)}
                onViewAllFiles={() => {
                  setFilesCategory('all');
                  scrollToSection('files');
                }}
                showInstallAction={!pwa.isInstalled}
                onOpenInstall={() => setInstallOpen(true)}
              />
            </section>

            <section
              id="files"
              aria-label="All files library"
              className="border-t border-[var(--ov-divider)]"
            >
              <FilesScreen
                docs={docs}
                activeCategory={filesCategory}
                onCategoryChange={setFilesCategory}
                defaultViewMode={prefs.defaultViewMode}
                onOpenPicker={triggerFilePicker}
                onOpenDoc={(d) => void openDocumentRecord(d)}
                onDocMenu={(d, e) => {
                  e.stopPropagation();
                  setMenuDoc(d);
                }}
                onToggleFavorite={(d, e) => void handleToggleFavorite(d, e)}
              />
            </section>

            <section
              id="saved"
              aria-label="Saved documents"
              className="border-t border-[var(--ov-divider)]"
            >
              <SavedScreen
                docs={docs}
                onOpenDoc={(d) => void openDocumentRecord(d)}
                onDocMenu={(d, e) => {
                  e.stopPropagation();
                  setMenuDoc(d);
                }}
                onToggleFavorite={(d, e) => void handleToggleFavorite(d, e)}
                onOpenPicker={triggerFilePicker}
              />
            </section>

            {/* Renders #settings, #formats, and #android vertically in continuous order */}
            <SettingsScreen
              prefs={prefs}
              onUpdatePrefs={setPrefs}
              onClearRecent={() => {
                liveBlobsRef.current.clear();
                void clearAllDocuments().then(() => setDocs([]));
              }}
              onClearCache={() => {
                liveBlobsRef.current.clear();
                void clearCachedBlobsOnly().then(() =>
                  setDocs((prev) => prev.map((d) => ({...d, hasLocalBlob: false})))
                );
              }}
              onOpenInstall={() => setInstallOpen(true)}
              isInstalled={pwa.isInstalled}
              docCount={docs.length}
            />
          </main>

          {/* Clean minimal footer */}
          <footer className="border-t border-[var(--ov-divider)] bg-[var(--ov-surface)]">
            <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-8 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-4 text-[13px] text-[var(--ov-muted)]">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-semibold text-[var(--ov-text)]">ONEVIEW</span>
                <span aria-hidden="true">·</span>
                <span>Local-first document viewer</span>
                <span aria-hidden="true">·</span>
                <span className="tabular-nums">v0.3.0</span>
              </div>
              <button
                type="button"
                onClick={() => scrollToSection('home')}
                className="inline-flex items-center gap-1.5 font-medium text-[var(--ov-text)] hover:text-[var(--ov-accent)] transition-colors"
              >
                <ArrowUp size={15} />
                <span>Back to top</span>
              </button>
            </div>
          </footer>
        </>
      )}

      {/* Document row contextual menu */}
      <OneViewDialog
        open={menuDoc !== null}
        title={menuDoc?.name ?? 'Document actions'}
        onClose={() => setMenuDoc(null)}
      >
        {menuDoc && (
          <div className="space-y-1.5">
            <button
              type="button"
              onClick={() => {
                const d = menuDoc;
                setMenuDoc(null);
                void openDocumentRecord(d);
              }}
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
            >
              <ExternalLink size={17} className="text-[var(--ov-muted)]" />
              <span>Open</span>
            </button>
            <button
              type="button"
              onClick={() => {
                const d = menuDoc;
                setMenuDoc(null);
                void handleToggleFavorite(d);
              }}
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
            >
              <Star
                size={17}
                className={menuDoc.isFavorite ? 'text-[var(--ov-accent)]' : 'text-[var(--ov-muted)]'}
                fill={menuDoc.isFavorite ? 'currentColor' : 'none'}
              />
              <span>{menuDoc.isFavorite ? 'Remove from saved' : 'Add to saved'}</span>
            </button>
            <button
              type="button"
              onClick={() => {
                const d = menuDoc;
                setMenuDoc(null);
                void handleDownloadDoc(d);
              }}
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
            >
              <Download size={17} className="text-[var(--ov-muted)]" />
              <span>Download / open externally</span>
            </button>
            <button
              type="button"
              onClick={() => {
                const d = menuDoc;
                setMenuDoc(null);
                setDetailsDoc(d);
              }}
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] transition-colors"
            >
              <Info size={17} className="text-[var(--ov-muted)]" />
              <span>File information</span>
            </button>
            <button
              type="button"
              onClick={() => {
                const d = menuDoc;
                setMenuDoc(null);
                void handleRemoveDoc(d);
              }}
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[#EF4444] hover:bg-[#EF4444]/10 transition-colors"
            >
              <Trash2 size={17} />
              <span>Remove from list</span>
            </button>
          </div>
        )}
      </OneViewDialog>

      {/* File details dialog */}
      <OneViewDialog
        open={detailsDoc !== null}
        title="File information"
        onClose={() => setDetailsDoc(null)}
      >
        {detailsDoc && (
          <dl className="space-y-3 text-[13px]">
            <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
              <dt className="text-[var(--ov-muted)]">Name</dt>
              <dd className="text-[var(--ov-text)] font-medium text-right break-all">
                {detailsDoc.name}
              </dd>
            </div>
            <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
              <dt className="text-[var(--ov-muted)]">Detected MIME</dt>
              <dd className="text-[var(--ov-text)] font-mono text-[12px] text-right">
                {detailsDoc.detectedMimeType}
              </dd>
            </div>
            <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
              <dt className="text-[var(--ov-muted)]">Signature</dt>
              <dd className="text-[var(--ov-text)] text-right">{detailsDoc.signatureLabel}</dd>
            </div>
            <div className="flex justify-between gap-4">
              <dt className="text-[var(--ov-muted)]">Size</dt>
              <dd className="text-[var(--ov-text)] tabular-nums text-right">
                {formatFileSize(detailsDoc.sizeBytes)}
              </dd>
            </div>
          </dl>
        )}
      </OneViewDialog>

      <InstallAppModal
        open={installOpen}
        onClose={() => setInstallOpen(false)}
        isInstallable={pwa.isInstallable}
        isInstalled={pwa.isInstalled}
        isIOS={pwa.isIOS}
        isAndroid={pwa.isAndroid}
        onInstallPwa={pwa.install}
      />

      <OfflineIndicator />
    </div>
  );
}
