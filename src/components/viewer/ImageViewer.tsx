import React, {useEffect, useState} from 'react';
import {ZoomIn, ZoomOut, RotateCw, RotateCcw, Maximize2} from 'lucide-react';
import {OneViewErrorState} from '../ui/OneViewUi';

export function ImageViewer({
  blob,
  fileName,
  immersive,
}: {
  blob: Blob;
  fileName: string;
  immersive: boolean;
}) {
  const [url, setUrl] = useState<string>('');
  const [zoom, setZoom] = useState(1);
  const [rotation, setRotation] = useState(0);
  const [dims, setDims] = useState<{w: number; h: number} | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const objectUrl = URL.createObjectURL(blob);
    setUrl(objectUrl);
    setFailed(false);
    return () => {
      URL.revokeObjectURL(objectUrl);
    };
  }, [blob]);

  if (failed) {
    return (
      <OneViewErrorState
        title="Could not decode image"
        message="This image file may be corrupted or use a codec not supported in your browser."
      />
    );
  }

  return (
    <div className="flex flex-col h-full">
      <div className="flex-1 overflow-auto bg-[var(--ov-bg)] flex items-center justify-center p-6">
        {url && (
          <img
            src={url}
            alt={fileName}
            referrerPolicy="no-referrer"
            onLoad={(e) => {
              const img = e.currentTarget;
              setDims({w: img.naturalWidth, h: img.naturalHeight});
            }}
            onError={() => setFailed(true)}
            style={{
              transform: `scale(${zoom}) rotate(${rotation}deg)`,
              transformOrigin: 'center center',
            }}
            className="max-w-full max-h-full object-contain rounded-lg transition-transform duration-150 select-none"
          />
        )}
      </div>

      {!immersive && (
        <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-t border-[var(--ov-divider)] flex items-center justify-between gap-3">
          <span className="text-[12px] text-[var(--ov-muted)] tabular-nums truncate">
            {dims ? `${dims.w} × ${dims.h} px` : 'Loading dimensions...'}
          </span>

          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={() => setZoom((z) => Math.max(0.25, Number((z - 0.25).toFixed(2))))}
              aria-label="Zoom out"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <ZoomOut size={18} />
            </button>
            <span className="text-[12px] text-[var(--ov-text)] tabular-nums w-12 text-center">
              {Math.round(zoom * 100)}%
            </span>
            <button
              type="button"
              onClick={() => setZoom((z) => Math.min(4, Number((z + 0.25).toFixed(2))))}
              aria-label="Zoom in"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <ZoomIn size={18} />
            </button>
            <button
              type="button"
              onClick={() => setRotation((r) => (r - 90) % 360)}
              aria-label="Rotate left"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <RotateCcw size={18} />
            </button>
            <button
              type="button"
              onClick={() => setRotation((r) => (r + 90) % 360)}
              aria-label="Rotate right"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <RotateCw size={18} />
            </button>
            <button
              type="button"
              onClick={() => {
                setZoom(1);
                setRotation(0);
              }}
              aria-label="Fit to screen"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <Maximize2 size={17} />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
