/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, {useCallback, useEffect, useRef, useState} from 'react';
import {
  Home,
  Folder,
  Star,
  Settings,
  Download,
  Trash2,
  ExternalLink,
  Info,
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
  PrimaryTab,
} from './core/models';
import {OneViewDialog, OneViewMark} from './components/ui/OneViewUi';
import {HomeScreen} from './components/screens/HomeScreen';
import {FilesScreen} from './components/screens/FilesScreen';
import {SavedScreen} from './components/screens/SavedScreen';
import {SettingsScreen} from './components/screens/SettingsScreen';
import {DocumentViewerShell} from './components/viewer/DocumentViewerShell';
import {InstallAppModal, OfflineIndicator} from './components/ui/InstallAppModal';
import {usePWAInstall} from './hooks/usePWAInstall';

type NavItem = {id: PrimaryTab; label: string; icon: React.ReactNode};

const NAV_ITEMS: NavItem[] = [
  {id: 'home', label: 'Home', icon: <Home size={20} strokeWidth={1.9} />},
  {id: 'files', label: 'Files', icon: <Folder size={20} strokeWidth={1.9} />},
  {id: 'saved', label: 'Saved', icon: <Star size={20} strokeWidth={1.9} />},
  {id: 'settings', label: 'Settings', icon: <Settings size={20} strokeWidth={1.9} />},
];

export default function App() {
  const [prefs, setPrefs] = useState<AppPreferences>(() => loadPreferences());
  const [activeTab, setActiveTab] = useState<PrimaryTab>('home');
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

  // Support external file launch via File Handling API when available (skips home screen!)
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
      className="h-full w-full flex flex-col lg:flex-row bg-[var(--ov-bg)] text-[var(--ov-text)] overflow-hidden"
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
        <div className="fixed inset-0 z-50 bg-[var(--ov-bg)]/90 backdrop-blur-sm border-2 border-dashed border-[var(--ov-accent)] flex items-center justify-center p-6 pointer-events-none">
          <div className="text-center">
            <p className="text-[20px] font-semibold text-[var(--ov-text)]">
              Drop document to open in ONEVIEW
            </p>
            <p className="mt-1 text-[14px] text-[var(--ov-muted)]">
              Processed locally — no uploads.
            </p>
          </div>
        </div>
      )}

      {/* Medium / tablet navigation rail (600px–1023px) */}
      {!activeDoc && (
        <aside className="hidden md:flex lg:hidden flex-col items-center w-20 shrink-0 border-r border-[var(--ov-divider)] bg-[var(--ov-surface)] py-5 gap-4">
          <OneViewMark size={30} />
          <nav className="flex flex-col items-center gap-2 mt-4" aria-label="Primary navigation">
            {NAV_ITEMS.map((item) => {
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  aria-label={item.label}
                  className={`w-14 h-14 rounded-2xl flex flex-col items-center justify-center gap-1 transition-colors ${
                    active
                      ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]'
                      : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
                  }`}
                >
                  {item.icon}
                  <span className="text-[10px] font-medium">{item.label}</span>
                </button>
              );
            })}
          </nav>
        </aside>
      )}

      {/* Desktop navigation rail */}
      {!activeDoc && (
        <aside className="hidden lg:flex flex-col w-60 shrink-0 border-r border-[var(--ov-divider)] bg-[var(--ov-surface)] p-4">
          <div className="flex items-center gap-3 px-2 py-2 mb-6">
            <OneViewMark size={30} />
            <span className="text-[17px] font-bold tracking-tight text-[var(--ov-text)]">
              ONEVIEW
            </span>
          </div>

          <nav className="space-y-1 flex-1" aria-label="Primary navigation">
            {NAV_ITEMS.map((item) => {
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  onClick={() => setActiveTab(item.id)}
                  className={`w-full h-11 px-3.5 rounded-xl flex items-center gap-3 text-[14px] font-medium transition-colors whitespace-nowrap ${
                    active
                      ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]'
                      : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]/60'
                  }`}
                >
                  {item.icon}
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        </aside>
      )}

      {/* Main viewport */}
      <div className="flex-1 min-w-0 min-h-0 flex flex-col">
        {activeDoc ? (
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
        ) : (
          <>
            <div className="flex-1 min-h-0 overflow-y-auto pb-20 md:pb-6">
              {activeTab === 'home' && (
                <HomeScreen
                  recentDocs={docs}
                  searchQuery={searchQuery}
                  onSearchChange={setSearchQuery}
                  onOpenPicker={triggerFilePicker}
                  onSelectCategory={(cat) => {
                    setFilesCategory(cat);
                    setActiveTab('files');
                  }}
                  onOpenDoc={(d) => void openDocumentRecord(d)}
                  onDocMenu={(d, e) => {
                    e.stopPropagation();
                    setMenuDoc(d);
                  }}
                  onToggleFavorite={(d, e) => void handleToggleFavorite(d, e)}
                  onViewAllFiles={() => {
                    setFilesCategory('all');
                    setActiveTab('files');
                  }}
                  showInstallAction={!pwa.isInstalled}
                  onOpenInstall={() => setInstallOpen(true)}
                />
              )}

              {activeTab === 'files' && (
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
              )}

              {activeTab === 'saved' && (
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
              )}

              {activeTab === 'settings' && (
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
              )}
            </div>

            {/* Mobile 4-tab bottom navigation */}
            <nav
              aria-label="Primary navigation"
              className="md:hidden fixed bottom-0 left-0 right-0 z-40 h-16 bg-[var(--ov-surface)]/95 backdrop-blur-md border-t border-[var(--ov-divider)] grid grid-cols-4"
            >
              {NAV_ITEMS.map((item) => {
                const active = activeTab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setActiveTab(item.id)}
                    className={`flex flex-col items-center justify-center gap-1 min-h-[48px] transition-colors ${
                      active ? 'text-[var(--ov-accent)]' : 'text-[var(--ov-muted)]'
                    }`}
                  >
                    {item.icon}
                    <span className="text-[11px] font-medium whitespace-nowrap">
                      {item.label}
                    </span>
                  </button>
                );
              })}
            </nav>
          </>
        )}
      </div>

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
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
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
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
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
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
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
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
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
              className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[#EF4444] hover:bg-[#EF4444]/10"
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
