import React, {useState} from 'react';
import {
  ArrowLeft,
  Star,
  Download,
  Info,
  MoreVertical,
  Maximize2,
  Minimize2,
} from 'lucide-react';
import type {DocumentRecord} from '../../core/models';
import {findFormatById} from '../../core/formatRegistry';
import {formatFileSize} from '../../core/formatters';
import {OneViewDialog, OneViewErrorState} from '../ui/OneViewUi';
import {PdfViewer} from './PdfViewer';
import {TextViewer} from './TextViewer';
import {CsvViewer} from './CsvViewer';
import {ImageViewer} from './ImageViewer';
import {HtmlViewer} from './HtmlViewer';
import {ArchiveViewer} from './ArchiveViewer';

type Props = {
  record: DocumentRecord;
  blob: Blob | null;
  onBack: () => void;
  onToggleFavorite: () => void;
  onDownload: () => void;
  onPickReplacement: () => void;
  onPositionChange: (page: number, totalPages: number, zoom: number) => void;
};

export function DocumentViewerShell({
  record,
  blob,
  onBack,
  onToggleFavorite,
  onDownload,
  onPickReplacement,
  onPositionChange,
}: Props) {
  const [immersive, setImmersive] = useState(false);
  const [menuOpen, setMenuOpen] = useState(false);
  const [detailsOpen, setDetailsOpen] = useState(false);

  const fmt = findFormatById(record.formatId);
  const extLabel = record.extension ? record.extension.toUpperCase() : 'FILE';

  const renderContent = () => {
    if (!blob) {
      return (
        <OneViewErrorState
          title="File access expired"
          message="This file is too large to cache locally or was cleared from local browser storage. Select it again to reopen."
          primaryLabel="Open file again"
          onPrimary={onPickReplacement}
          secondaryLabel="View file details"
          onSecondary={() => setDetailsOpen(true)}
        />
      );
    }

    switch (record.engine) {
      case 'pdf_engine':
        return (
          <PdfViewer
            blob={blob}
            fileName={record.name}
            initialPage={record.readingPosition?.page}
            initialZoom={record.readingPosition?.zoom}
            immersive={immersive}
            onToggleImmersive={() => setImmersive((v) => !v)}
            onPositionChange={onPositionChange}
          />
        );
      case 'text_engine':
        return (
          <TextViewer
            blob={blob}
            extension={record.extension}
            immersive={immersive}
          />
        );
      case 'csv_engine':
        return <CsvViewer blob={blob} extension={record.extension} />;
      case 'image_engine':
        return (
          <ImageViewer
            blob={blob}
            fileName={record.name}
            immersive={immersive}
          />
        );
      case 'html_sandbox_engine':
        return <HtmlViewer blob={blob} />;
      case 'archive_zip_engine':
        return <ArchiveViewer blob={blob} />;
      default:
        return (
          <OneViewErrorState
            title="Can't open this file"
            message={
              fmt?.knownLimitations
                ? `This format isn't supported yet. ${fmt.knownLimitations}`
                : "This format isn't supported yet."
            }
            primaryLabel="Open with another app"
            onPrimary={onDownload}
            secondaryLabel="View file details"
            onSecondary={() => setDetailsOpen(true)}
          />
        );
    }
  };

  return (
    <div className="flex flex-col h-full bg-[var(--ov-bg)]">
      {!immersive && (
        <header className="shrink-0 h-14 px-3 sm:px-4 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)] flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 min-w-0 flex-1">
            <button
              type="button"
              onClick={onBack}
              aria-label="Back"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)] shrink-0"
            >
              <ArrowLeft size={20} />
            </button>
            <div className="min-w-0 flex-1">
              <h1 className="text-[15px] font-semibold text-[var(--ov-text)] truncate">
                {record.name}
              </h1>
              <div className="text-[11px] text-[var(--ov-muted)] tabular-nums truncate">
                {extLabel} · {formatFileSize(record.sizeBytes)}
              </div>
            </div>
          </div>

          <div className="flex items-center gap-0.5 shrink-0">
            <button
              type="button"
              onClick={onToggleFavorite}
              aria-label={record.isFavorite ? 'Remove from saved' : 'Save document'}
              className={`min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl transition-colors ${
                record.isFavorite
                  ? 'text-[var(--ov-accent)]'
                  : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]'
              }`}
            >
              <Star size={19} fill={record.isFavorite ? 'currentColor' : 'none'} />
            </button>
            <button
              type="button"
              onClick={() => setMenuOpen(true)}
              aria-label="More options"
              className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
            >
              <MoreVertical size={19} />
            </button>
          </div>
        </header>
      )}

      <main className="flex-1 min-h-0 relative">
        {renderContent()}
        {immersive && (
          <button
            type="button"
            onClick={() => setImmersive(false)}
            aria-label="Exit full screen"
            className="fixed top-4 right-4 z-40 h-10 px-3 rounded-xl bg-[var(--ov-surface)]/90 backdrop-blur border border-[var(--ov-divider)] text-[var(--ov-text)] text-[12px] font-medium inline-flex items-center gap-1.5"
          >
            <Minimize2 size={14} />
            Show controls
          </button>
        )}
      </main>

      <OneViewDialog open={menuOpen} title="Document options" onClose={() => setMenuOpen(false)}>
        <div className="space-y-1.5">
          <button
            type="button"
            onClick={() => {
              setMenuOpen(false);
              setImmersive((v) => !v);
            }}
            className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
          >
            <Maximize2 size={17} className="text-[var(--ov-muted)]" />
            <span>{immersive ? 'Exit full screen' : 'Full-screen reading mode'}</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setMenuOpen(false);
              setDetailsOpen(true);
            }}
            className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
          >
            <Info size={17} className="text-[var(--ov-muted)]" />
            <span>File details</span>
          </button>
          <button
            type="button"
            onClick={() => {
              setMenuOpen(false);
              onDownload();
            }}
            className="w-full h-12 px-3.5 rounded-xl flex items-center gap-3 text-[14px] text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
          >
            <Download size={17} className="text-[var(--ov-muted)]" />
            <span>Download / open with another app</span>
          </button>
        </div>
      </OneViewDialog>

      <OneViewDialog open={detailsOpen} title="File details" onClose={() => setDetailsOpen(false)}>
        <dl className="space-y-3 text-[13px]">
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">File name</dt>
            <dd className="text-[var(--ov-text)] font-medium text-right break-all">{record.name}</dd>
          </div>
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">Format</dt>
            <dd className="text-[var(--ov-text)] text-right">{fmt?.label ?? 'Unrecognized format'}</dd>
          </div>
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">Detected MIME</dt>
            <dd className="text-[var(--ov-text)] font-mono text-[12px] text-right">{record.detectedMimeType}</dd>
          </div>
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">Signature</dt>
            <dd className="text-[var(--ov-text)] text-right">{record.signatureLabel}</dd>
          </div>
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">File size</dt>
            <dd className="text-[var(--ov-text)] tabular-nums text-right">{formatFileSize(record.sizeBytes)}</dd>
          </div>
          <div className="flex justify-between gap-4 border-b border-[var(--ov-divider)] pb-2">
            <dt className="text-[var(--ov-muted)]">Capability level</dt>
            <dd className="text-[var(--ov-text)] text-right">
              Level {record.capabilityLevel} {record.capabilityLevel === 0 ? '(Unsupported yet)' : '(Read-only)'}
            </dd>
          </div>
          <div className="flex justify-between gap-4">
            <dt className="text-[var(--ov-muted)]">Android engine</dt>
            <dd className="text-[var(--ov-text)] text-right max-w-[220px]">
              {fmt?.androidEngine ?? 'None'}
            </dd>
          </div>
        </dl>
      </OneViewDialog>
    </div>
  );
}
