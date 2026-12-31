import React from 'react';
import {Download, Smartphone, Share2, ExternalLink, CheckCircle2, WifiOff} from 'lucide-react';
import {OneViewDialog} from './OneViewUi';
import {useOnlineStatus} from '../../hooks/usePWAInstall';

export const DIRECT_APK_RELEASE_URL =
  'https://github.com/angel1237ik-hash/ONEVIEW-Android/releases/download/latest-debug/ONEVIEW-latest-debug.apk';
export const VERIFIED_ACTIONS_RUN_URL =
  'https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307134';

type InstallModalProps = {
  open: boolean;
  onClose: () => void;
  isInstallable: boolean;
  isInstalled: boolean;
  isIOS: boolean;
  isAndroid: boolean;
  onInstallPwa: () => Promise<boolean>;
};

export function InstallAppModal({
  open,
  onClose,
  isInstallable,
  isInstalled,
  isIOS,
  isAndroid,
  onInstallPwa,
}: InstallModalProps) {
  return (
    <OneViewDialog open={open} title="Install ONEVIEW on mobile" onClose={onClose}>
      <div className="space-y-4">
        {/* Option 1: Instant Mobile Web App (PWA) */}
        <div className="rounded-2xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] p-4 space-y-3">
          <div className="flex items-start gap-3">
            <span className="w-10 h-10 rounded-xl bg-[var(--ov-accent)]/12 text-[var(--ov-accent)] flex items-center justify-center shrink-0">
              <Smartphone size={19} />
            </span>
            <div className="min-w-0">
              <h4 className="text-[15px] font-semibold text-[var(--ov-text)]">
                Instant install (works offline)
              </h4>
              <p className="mt-0.5 text-[13px] text-[var(--ov-muted)] leading-relaxed">
                Adds ONEVIEW directly to your phone home screen — no APK transfer or store needed.
              </p>
            </div>
          </div>

          {isInstalled ? (
            <div className="flex items-center gap-2 text-[13px] font-medium text-[#22C55E] px-1">
              <CheckCircle2 size={16} />
              <span>Already installed on this device.</span>
            </div>
          ) : isInstallable ? (
            <button
              type="button"
              onClick={() => {
                void onInstallPwa().then((accepted) => {
                  if (accepted) onClose();
                });
              }}
              className="w-full h-11 rounded-xl bg-[var(--ov-accent)] text-white text-[14px] font-semibold inline-flex items-center justify-center gap-2 hover:opacity-92 transition-opacity"
            >
              <Download size={17} />
              <span>Install ONEVIEW now</span>
            </button>
          ) : isIOS ? (
            <div className="rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-3 text-[13px] text-[var(--ov-muted)] space-y-1.5">
              <div className="flex items-center gap-2 text-[var(--ov-text)] font-medium">
                <Share2 size={15} className="text-[var(--ov-accent)]" />
                <span>Install on iPhone / iPad (Safari)</span>
              </div>
              <p>1. Tap the <strong className="text-[var(--ov-text)]">Share</strong> icon in Safari.</p>
              <p>2. Scroll down and tap <strong className="text-[var(--ov-text)]">Add to Home Screen</strong>.</p>
            </div>
          ) : (
            <div className="rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-3 text-[13px] text-[var(--ov-muted)] space-y-1.5">
              <p className="text-[var(--ov-text)] font-medium">
                {isAndroid ? 'Install via Chrome / Edge menu' : 'Install from your browser menu'}
              </p>
              <p>
                Open this page in your phone browser, tap the menu (<strong className="text-[var(--ov-text)]">⋮</strong>), and select{' '}
                <strong className="text-[var(--ov-text)]">Install app</strong> or{' '}
                <strong className="text-[var(--ov-text)]">Add to Home screen</strong>.
              </p>
            </div>
          )}
        </div>

        {/* Option 2: Native Android APK */}
        <div className="rounded-2xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] p-4 space-y-3">
          <div className="space-y-1">
            <h4 className="text-[15px] font-semibold text-[var(--ov-text)]">
              Native Android APK (direct download)
            </h4>
            <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
              Full offline Kotlin viewer with DOCX, XLSX, PPTX, ODT, ODS, ODP, EPUB, RTF, PDF, and ZIP/CBZ/TAR/GZ support. No GitHub login or unzipping needed.
            </p>
          </div>

          <a
            href={DIRECT_APK_RELEASE_URL}
            target="_blank"
            rel="noopener noreferrer"
            className="w-full h-11 rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] text-[var(--ov-text)] text-[14px] font-medium inline-flex items-center justify-center gap-2 hover:bg-[var(--ov-elevated)] transition-colors"
          >
            <Download size={16} className="text-[var(--ov-accent)]" />
            <span>Download Android APK (~20 MB)</span>
          </a>

          <p className="text-[12px] text-[var(--ov-muted)] leading-relaxed">
            After downloading, tap <span className="font-mono">ONEVIEW-latest-debug.apk</span> on your Android phone and allow installing from your browser if prompted. Latest verified build:{' '}
            <a
              href={VERIFIED_ACTIONS_RUN_URL}
              target="_blank"
              rel="noopener noreferrer"
              className="text-[var(--ov-accent)] hover:underline inline-flex items-center gap-1"
            >
              <span>CI Run #52792307134</span>
              <ExternalLink size={11} />
            </a>
            .
          </p>
        </div>
      </div>
    </OneViewDialog>
  );
}

export function OfflineIndicator() {
  const isOnline = useOnlineStatus();
  if (isOnline) return null;

  return (
    <div className="fixed bottom-4 left-4 z-50 flex items-center gap-2 rounded-xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] shadow-[var(--ov-shadow-md)] px-3.5 py-2.5 text-[12px] font-medium text-[var(--ov-text)]">
      <WifiOff size={14} className="text-[var(--color-ov-warning)] shrink-0" />
      <span>Offline mode — local files remain available.</span>
    </div>
  );
}
