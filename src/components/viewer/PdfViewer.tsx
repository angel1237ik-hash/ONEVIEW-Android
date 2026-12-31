import React, {useEffect, useRef, useState, useCallback} from 'react';
import * as pdfjsLib from 'pdfjs-dist';
import pdfWorkerUrl from 'pdfjs-dist/build/pdf.worker.min.mjs?url';
import {
  ChevronLeft,
  ChevronRight,
  ZoomIn,
  ZoomOut,
  Search,
  Lock,
  Maximize2,
  Minimize2,
  X,
} from 'lucide-react';
import {OneViewErrorState, OneViewLoadingIndicator} from '../ui/OneViewUi';

pdfjsLib.GlobalWorkerOptions.workerSrc = pdfWorkerUrl;

type PdfViewerProps = {
  blob: Blob;
  fileName: string;
  initialPage?: number;
  initialZoom?: number;
  immersive: boolean;
  onToggleImmersive: () => void;
  onPositionChange: (page: number, totalPages: number, zoom: number) => void;
};

type SearchHit = {page: number; snippet: string};

export function PdfViewer({
  blob,
  initialPage = 1,
  initialZoom = 1,
  immersive,
  onToggleImmersive,
  onPositionChange,
}: PdfViewerProps) {
  const [pdfDoc, setPdfDoc] = useState<pdfjsLib.PDFDocumentProxy | null>(null);
  const [numPages, setNumPages] = useState(0);
  const [currentPage, setCurrentPage] = useState(initialPage);
  const [zoom, setZoom] = useState(initialZoom);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<{title: string; message: string} | null>(null);
  const [passwordNeeded, setPasswordNeeded] = useState(false);
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [passwordInput, setPasswordInput] = useState('');
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchHits, setSearchHits] = useState<SearchHit[]>([]);
  const [searching, setSearching] = useState(false);

  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);
  const renderTaskRef = useRef<pdfjsLib.RenderTask | null>(null);

  const loadPdf = useCallback(
    async (password?: string) => {
      setLoading(true);
      setError(null);
      setPasswordError(null);
      try {
        const buffer = await blob.arrayBuffer();
        const loadingTask = pdfjsLib.getDocument({
          data: new Uint8Array(buffer),
          password: password || undefined,
        });
        const doc = await loadingTask.promise;
        setPdfDoc(doc);
        setNumPages(doc.numPages);
        const safePage = Math.max(1, Math.min(initialPage, doc.numPages));
        setCurrentPage(safePage);
        setPasswordNeeded(false);
        setLoading(false);
      } catch (err: unknown) {
        const e = err as {name?: string; code?: number; message?: string};
        if (e?.name === 'PasswordException') {
          setPasswordNeeded(true);
          setLoading(false);
          if (e.code === 2) {
            setPasswordError('Incorrect password. Please try again.');
          }
          return;
        }
        setLoading(false);
        setError({
          title: 'Could not open this PDF',
          message:
            'The file appears to be corrupted, incomplete, or uses an unsupported PDF feature.',
        });
      }
    },
    [blob, initialPage]
  );

  useEffect(() => {
    void loadPdf();
    return () => {
      renderTaskRef.current?.cancel();
    };
  }, [loadPdf]);

  useEffect(() => {
    if (!pdfDoc || !canvasRef.current) return;
    let cancelled = false;

    async function renderPage() {
      if (!pdfDoc || !canvasRef.current) return;
      renderTaskRef.current?.cancel();

      try {
        const page = await pdfDoc.getPage(currentPage);
        if (cancelled) return;

        const containerWidth = containerRef.current?.clientWidth
          ? Math.max(280, containerRef.current.clientWidth - 40)
          : 720;
        const baseViewport = page.getViewport({scale: 1});
        const fitScale = Math.min(1.6, containerWidth / baseViewport.width);
        const scale = Math.max(0.4, Math.min(3.2, fitScale * zoom));
        const dpr = Math.min(window.devicePixelRatio || 1, 2);
        const viewport = page.getViewport({scale: scale * dpr});

        const canvas = canvasRef.current;
        const ctx = canvas.getContext('2d');
        if (!ctx) return;

        canvas.width = Math.floor(viewport.width);
        canvas.height = Math.floor(viewport.height);
        canvas.style.width = `${Math.floor(viewport.width / dpr)}px`;
        canvas.style.height = `${Math.floor(viewport.height / dpr)}px`;

        ctx.fillStyle = '#FFFFFF';
        ctx.fillRect(0, 0, canvas.width, canvas.height);

        const task = page.render({
          canvasContext: ctx,
          canvas,
          viewport,
        });
        renderTaskRef.current = task;
        await task.promise;
        if (!cancelled) {
          onPositionChange(currentPage, pdfDoc.numPages, zoom);
        }
      } catch (err: unknown) {
        const e = err as {name?: string};
        if (e?.name !== 'RenderingCancelledException' && !cancelled) {
          setError({
            title: 'Page rendering failed',
            message: `Unable to render page ${currentPage}. Try another page or zoom level.`,
          });
        }
      }
    }

    void renderPage();
    return () => {
      cancelled = true;
    };
  }, [pdfDoc, currentPage, zoom, onPositionChange]);

  const handleSearch = useCallback(async () => {
    if (!pdfDoc || !searchQuery.trim()) {
      setSearchHits([]);
      return;
    }
    setSearching(true);
    const q = searchQuery.trim().toLowerCase();
    const hits: SearchHit[] = [];
    const pageLimit = Math.min(pdfDoc.numPages, 150);
    for (let p = 1; p <= pageLimit; p++) {
      const page = await pdfDoc.getPage(p);
      const content = await page.getTextContent();
      const text = content.items
        .map((item) => ('str' in item ? item.str : ''))
        .join(' ');
      const idx = text.toLowerCase().indexOf(q);
      if (idx !== -1) {
        const start = Math.max(0, idx - 28);
        const end = Math.min(text.length, idx + q.length + 38);
        hits.push({page: p, snippet: text.slice(start, end).trim()});
      }
    }
    setSearchHits(hits);
    setSearching(false);
    if (hits.length > 0) setCurrentPage(hits[0].page);
  }, [pdfDoc, searchQuery]);

  if (passwordNeeded) {
    return (
      <div className="flex flex-col items-center justify-center h-full min-h-[340px] px-6">
        <div className="w-full max-w-sm rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-6 text-center">
          <div className="w-11 h-11 rounded-xl bg-[var(--ov-elevated)] flex items-center justify-center text-[var(--ov-accent)] mx-auto mb-3">
            <Lock size={20} />
          </div>
          <h2 className="text-[17px] font-semibold text-[var(--ov-text)]">
            Password required
          </h2>
          <p className="mt-1.5 text-[13px] text-[var(--ov-muted)]">
            This PDF is encrypted. Enter its password to view it locally. Passwords are never saved.
          </p>
          <form
            className="mt-4 space-y-3"
            onSubmit={(e) => {
              e.preventDefault();
              void loadPdf(passwordInput);
            }}
          >
            <input
              type="password"
              value={passwordInput}
              onChange={(e) => setPasswordInput(e.target.value)}
              placeholder="Document password"
              autoFocus
              className="w-full h-11 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] px-3.5 text-[14px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
            />
            {passwordError && (
              <p className="text-[12px] text-[#EF4444] text-left">{passwordError}</p>
            )}
            <button
              type="submit"
              className="w-full h-11 rounded-xl bg-[var(--ov-accent)] text-white text-[14px] font-medium hover:opacity-90"
            >
              Unlock PDF
            </button>
          </form>
        </div>
      </div>
    );
  }

  if (loading) return <OneViewLoadingIndicator label="Rendering PDF..." />;
  if (error) return <OneViewErrorState title={error.title} message={error.message} />;

  return (
    <div className="flex flex-col h-full">
      {searchOpen && !immersive && (
        <div className="px-4 py-2.5 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)]">
          <form
            onSubmit={(e) => {
              e.preventDefault();
              void handleSearch();
            }}
            className="flex items-center gap-2 max-w-2xl mx-auto"
          >
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Find text in PDF..."
              autoFocus
              className="flex-1 h-10 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] px-3.5 text-[14px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
            />
            <button
              type="submit"
              className="h-10 px-4 rounded-xl bg-[var(--ov-accent)] text-white text-[13px] font-medium whitespace-nowrap"
            >
              {searching ? 'Searching...' : 'Find'}
            </button>
            <button
              type="button"
              onClick={() => {
                setSearchOpen(false);
                setSearchHits([]);
              }}
              aria-label="Close search"
              className="min-h-[40px] min-w-[40px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)]"
            >
              <X size={16} />
            </button>
          </form>
          {searchHits.length > 0 && (
            <div className="mt-2 max-w-2xl mx-auto flex flex-wrap gap-2">
              {searchHits.slice(0, 12).map((hit, idx) => (
                <button
                  key={`${hit.page}-${idx}`}
                  type="button"
                  onClick={() => setCurrentPage(hit.page)}
                  className={`px-3 py-1.5 rounded-lg text-[12px] whitespace-nowrap border transition-colors ${
                    hit.page === currentPage
                      ? 'bg-[var(--ov-accent)] text-white border-transparent'
                      : 'bg-[var(--ov-bg)] text-[var(--ov-text)] border-[var(--ov-divider)] hover:border-[var(--ov-divider-strong)]'
                  }`}
                >
                  Page {hit.page}
                </button>
              ))}
            </div>
          )}
        </div>
      )}

      {/* Original white PDF page preserved regardless of dark mode */}
      <div
        ref={containerRef}
        onDoubleClick={onToggleImmersive}
        className="flex-1 overflow-auto bg-[var(--ov-bg)] flex justify-center items-start p-5"
      >
        <div className="rounded-lg shadow-lg overflow-hidden bg-white">
          <canvas ref={canvasRef} className="block" />
        </div>
      </div>

      {!immersive && (
        <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-t border-[var(--ov-divider)] flex items-center justify-between gap-2">
          <div className="flex items-center gap-1">
            <button
              type="button"
              disabled={currentPage <= 1}
              onClick={() => setCurrentPage((p) => Math.max(1, p - 1))}
              aria-label="Previous page"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] disabled:opacity-35 hover:bg-[var(--ov-elevated)]"
            >
              <ChevronLeft size={19} />
            </button>
            <span className="text-[13px] font-medium text-[var(--ov-text)] tabular-nums px-1.5 whitespace-nowrap">
              {currentPage} / {numPages}
            </span>
            <button
              type="button"
              disabled={currentPage >= numPages}
              onClick={() => setCurrentPage((p) => Math.min(numPages, p + 1))}
              aria-label="Next page"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] disabled:opacity-35 hover:bg-[var(--ov-elevated)]"
            >
              <ChevronRight size={19} />
            </button>
          </div>

          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={() => setZoom((z) => Math.max(0.5, Number((z - 0.25).toFixed(2))))}
              aria-label="Zoom out"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <ZoomOut size={18} />
            </button>
            <span className="hidden sm:inline text-[12px] text-[var(--ov-muted)] tabular-nums w-11 text-center">
              {Math.round(zoom * 100)}%
            </span>
            <button
              type="button"
              onClick={() => setZoom((z) => Math.min(2.5, Number((z + 0.25).toFixed(2))))}
              aria-label="Zoom in"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <ZoomIn size={18} />
            </button>
            <button
              type="button"
              onClick={() => setSearchOpen((s) => !s)}
              aria-label="Search in PDF"
              className={`min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl transition-colors ${
                searchOpen
                  ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]'
                  : 'text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]'
              }`}
            >
              <Search size={18} />
            </button>
            <button
              type="button"
              onClick={onToggleImmersive}
              aria-label={immersive ? 'Exit full screen' : 'Full screen'}
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              {immersive ? <Minimize2 size={18} /> : <Maximize2 size={18} />}
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
