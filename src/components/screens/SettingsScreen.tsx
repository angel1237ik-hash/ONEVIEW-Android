import React, {useState} from 'react';
import {
  ChevronRight,
  Trash2,
  ShieldCheck,
  FileCheck2,
  ArrowLeft,
  Info,
  FolderCode,
  Smartphone,
} from 'lucide-react';
import type {
  AccentChoice,
  AppPreferences,
  TextScaleChoice,
  ThemeMode,
} from '../../core/models';
import {FORMAT_REGISTRY} from '../../core/formatRegistry';
import {OneViewDialog} from '../ui/OneViewUi';

type Props = {
  prefs: AppPreferences;
  onUpdatePrefs: (next: AppPreferences) => void;
  onClearRecent: () => void;
  onClearCache: () => void;
  onOpenInstall?: () => void;
  isInstalled?: boolean;
  docCount: number;
};

const ANDROID_TREE_SUMMARY = `android/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/libs.versions.toml
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/values/{colors,strings,themes}.xml
        │   └── kotlin/com/oneview/app/
        │       ├── OneViewApplication.kt
        │       ├── MainActivity.kt
        │       ├── navigation/OneViewNavHost.kt
        │       ├── core/
        │       │   ├── model/DocumentModels.kt
        │       │   ├── designsystem/{Color,Type,Shape,Theme,Components}.kt
        │       │   ├── document/DocumentEngine.kt
        │       │   ├── detection/{FormatRegistry,FileDetector,SignatureSniffer,FilenameHelper}.kt
        │       │   ├── io/{SafeZipReader,SafeXmlParser,TextStreamDecoder}.kt
        │       │   ├── routing/DocumentRouter.kt
        │       │   ├── storage/UriDocumentAccess.kt
        │       │   └── database/{OneViewDatabase,PreferencesStore}.kt
        │       ├── engines/
        │       │   ├── pdf/PdfDocumentEngine.kt
        │       │   ├── text/TextDocumentEngine.kt
        │       │   ├── image/ImageDocumentEngine.kt
        │       │   ├── web/RichWebDocumentEngine.kt
        │       │   ├── structured/StructuredParsers.kt
        │       │   ├── office/{OfficeEngineBoundary,OfficeParsers,OfficeDocumentEngine}.kt
        │       │   ├── epub/{EpubParser,EpubDocumentEngine}.kt
        │       │   └── archive/ArchiveDocumentEngine.kt
        │       └── features/
        │           ├── home/HomeScreen.kt
        │           ├── files/FilesScreen.kt
        │           ├── saved/SavedScreen.kt
        │           ├── settings/SettingsScreen.kt
        │           └── viewer/{ViewerScreen,RichViewerComponents}.kt
        └── test/
            ├── kotlin/com/oneview/app/*.kt
            └── resources/fixtures/*

documentation/
├── ANDROID_RUNTIME_TEST_REPORT.md
├── PDF_RUNTIME_TEST_REPORT.md
├── PDF_RENDERING_ROOT_CAUSE_REPORT.md
├── PROJECT_STATUS.md
├── NATIVE_BUILD_STATUS.md
├── COMPREHENSIVE_QA_REPORT.md
├── DIRECT_APK_DOWNLOAD.md
├── FORMAT_SUPPORT.md
├── ARCHITECTURE.md
├── DEPENDENCIES.md
├── KNOWN_ISSUES.md
├── TEST_PLAN.md
└── CHANGELOG.md`;

export function SettingsScreen({
  prefs,
  onUpdatePrefs,
  onClearRecent,
  onClearCache,
  onOpenInstall,
  isInstalled = false,
  docCount,
}: Props) {
  const [subView, setSubView] = useState<'main' | 'formats' | 'android'>('main');
  const [confirmClear, setConfirmClear] = useState<'recent' | 'cache' | null>(null);

  if (subView === 'formats') {
    const activeCount = FORMAT_REGISTRY.filter((f) => f.level > 0).length;
    return (
      <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-5">
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setSubView('main')}
            aria-label="Back to settings"
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
          >
            <ArrowLeft size={20} />
          </button>
          <div>
            <h1 className="text-[22px] font-bold text-[var(--ov-text)]">Supported formats</h1>
            <p className="text-[13px] text-[var(--ov-muted)]">
              {activeCount} of {FORMAT_REGISTRY.length} format groups active in this build (read-only).
            </p>
          </div>
        </div>

        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] divide-y divide-[var(--ov-divider)]">
          {FORMAT_REGISTRY.map((fmt) => (
            <div key={fmt.id} className="p-4 sm:p-5 space-y-1.5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">{fmt.label}</h3>
                <span
                  className={`text-[12px] font-medium ${
                    fmt.level > 0 ? 'text-[#22C55E]' : 'text-[var(--ov-muted)]'
                  }`}
                >
                  Level {fmt.level} · {fmt.level > 0 ? 'Active (offline)' : 'Planned'}
                </span>
              </div>
              <p className="text-[12px] text-[var(--ov-muted)] font-mono">
                {fmt.extensions.map((e) => `.${e}`).join(' ')}
              </p>
              <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
                {fmt.knownLimitations}
              </p>
            </div>
          ))}
        </div>
      </div>
    );
  }

  if (subView === 'android') {
    return (
      <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-5">
        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => setSubView('main')}
            aria-label="Back to settings"
            className="min-h-[44px] min-w-[44px] flex items-center justify-center rounded-xl text-[var(--ov-text)] hover:bg-[var(--ov-elevated)]"
          >
            <ArrowLeft size={20} />
          </button>
          <div>
            <h1 className="text-[22px] font-bold text-[var(--ov-text)]">Android project & docs</h1>
            <p className="text-[13px] text-[var(--ov-muted)]">
              Workspace layout for Kotlin/Jetpack Compose and continuity docs.
            </p>
          </div>
        </div>

        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-5 space-y-3">
          <p className="text-[14px] text-[var(--ov-text)] leading-relaxed">
            The native Android Kotlin/Jetpack Compose project is stored in the repository under{' '}
            <span className="font-mono text-[13px]">/android/</span> and project continuity, build,
            download, and QA documentation lives under{' '}
            <span className="font-mono text-[13px]">/documentation/</span>.
          </p>
          <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
            Verification notice: Native Kotlin compilation, unit tests, Android Lint, APK/AAB
            validation, and headless Android 14 (API 34) emulator runtime tests run automatically in
            GitHub Actions. Physical multi-API and external app share checks remain manual.
          </p>
          <pre className="p-4 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] text-[12px] font-mono text-[var(--ov-text)] overflow-x-auto leading-relaxed">
            {ANDROID_TREE_SUMMARY}
          </pre>
        </div>
      </div>
    );
  }

  return (
    <div className="max-w-3xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-7">
      <header>
        <h1 className="text-[26px] font-bold tracking-tight text-[var(--ov-text)]">Settings</h1>
      </header>

      {/* Appearance */}
      <section className="space-y-3">
        <h2 className="text-[13px] font-semibold text-[var(--ov-muted)] px-1">Appearance</h2>
        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] divide-y divide-[var(--ov-divider)]">
          <div className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <div className="text-[15px] font-medium text-[var(--ov-text)]">Theme</div>
              <div className="text-[13px] text-[var(--ov-muted)]">Choose dark, light, or match system.</div>
            </div>
            <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)] self-start sm:self-auto">
              {(['system', 'light', 'dark'] as ThemeMode[]).map((mode) => (
                <button
                  key={mode}
                  type="button"
                  onClick={() => onUpdatePrefs({...prefs, theme: mode})}
                  className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-colors whitespace-nowrap ${
                    prefs.theme === mode
                      ? 'bg-[var(--ov-surface)] text-[var(--ov-text)]'
                      : 'text-[var(--ov-muted)]'
                  }`}
                >
                  {mode}
                </button>
              ))}
            </div>
          </div>

          <div className="p-4 flex items-center justify-between gap-3">
            <div>
              <div className="text-[15px] font-medium text-[var(--ov-text)]">Accent color</div>
              <div className="text-[13px] text-[var(--ov-muted)]">Primary buttons and active controls.</div>
            </div>
            <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)]">
              {(['blue', 'violet'] as AccentChoice[]).map((acc) => (
                <button
                  key={acc}
                  type="button"
                  onClick={() => onUpdatePrefs({...prefs, accent: acc})}
                  className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-colors whitespace-nowrap ${
                    prefs.accent === acc
                      ? 'bg-[var(--ov-surface)] text-[var(--ov-text)]'
                      : 'text-[var(--ov-muted)]'
                  }`}
                >
                  {acc}
                </button>
              ))}
            </div>
          </div>

          <div className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <div>
              <div className="text-[15px] font-medium text-[var(--ov-text)]">Text size</div>
              <div className="text-[13px] text-[var(--ov-muted)]">Applies across lists and interface copy.</div>
            </div>
            <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)] self-start sm:self-auto">
              {(['compact', 'default', 'large'] as TextScaleChoice[]).map((scale) => (
                <button
                  key={scale}
                  type="button"
                  onClick={() => onUpdatePrefs({...prefs, textScale: scale})}
                  className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-colors whitespace-nowrap ${
                    prefs.textScale === scale
                      ? 'bg-[var(--ov-surface)] text-[var(--ov-text)]'
                      : 'text-[var(--ov-muted)]'
                  }`}
                >
                  {scale}
                </button>
              ))}
            </div>
          </div>
        </div>
      </section>

      {/* Documents */}
      <section className="space-y-3">
        <h2 className="text-[13px] font-semibold text-[var(--ov-muted)] px-1">Documents</h2>
        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] divide-y divide-[var(--ov-divider)]">
          <div className="p-4 flex items-center justify-between gap-3">
            <div>
              <div className="text-[15px] font-medium text-[var(--ov-text)]">
                Remember reading position
              </div>
              <div className="text-[13px] text-[var(--ov-muted)]">
                Restore the last page and zoom when reopening PDFs.
              </div>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={prefs.rememberReadingPosition}
              onClick={() =>
                onUpdatePrefs({
                  ...prefs,
                  rememberReadingPosition: !prefs.rememberReadingPosition,
                })
              }
              className={`w-12 h-7 rounded-full p-1 transition-colors shrink-0 ${
                prefs.rememberReadingPosition
                  ? 'bg-[var(--ov-accent)]'
                  : 'bg-[var(--ov-elevated)] border border-[var(--ov-divider)]'
              }`}
            >
              <span
                className={`block w-5 h-5 rounded-full bg-white transition-transform ${
                  prefs.rememberReadingPosition ? 'translate-x-5' : 'translate-x-0'
                }`}
              />
            </button>
          </div>

          <button
            type="button"
            onClick={() => setConfirmClear('recent')}
            className="w-full p-4 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)] transition-colors text-left"
          >
            <div className="flex items-center gap-3">
              <Trash2 size={18} className="text-[var(--ov-muted)]" />
              <div>
                <div className="text-[15px] font-medium text-[var(--ov-text)]">
                  Clear recent files
                </div>
                <div className="text-[13px] text-[var(--ov-muted)] tabular-nums">
                  {docCount} recorded {docCount === 1 ? 'document' : 'documents'}
                </div>
              </div>
            </div>
            <ChevronRight size={17} className="text-[var(--ov-muted)]" />
          </button>

          <button
            type="button"
            onClick={() => setConfirmClear('cache')}
            className="w-full p-4 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)] transition-colors text-left"
          >
            <div className="flex items-center gap-3">
              <Trash2 size={18} className="text-[var(--ov-muted)]" />
              <div>
                <div className="text-[15px] font-medium text-[var(--ov-text)]">
                  Clear temporary file cache
                </div>
                <div className="text-[13px] text-[var(--ov-muted)]">
                  Removes locally cached copies while keeping history metadata.
                </div>
              </div>
            </div>
            <ChevronRight size={17} className="text-[var(--ov-muted)]" />
          </button>
        </div>
      </section>

      {/* Privacy */}
      <section className="space-y-3">
        <h2 className="text-[13px] font-semibold text-[var(--ov-muted)] px-1">Privacy</h2>
        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-4 flex items-start gap-3">
          <ShieldCheck size={20} className="text-[#22C55E] shrink-0 mt-0.5" />
          <div className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
            All documents opened in ONEVIEW are processed locally on your device. No files are
            uploaded to external servers, no passwords are saved, and HTML previews run inside a
            restricted offline sandbox.
          </div>
        </div>
      </section>

      {/* About */}
      <section className="space-y-3">
        <h2 className="text-[13px] font-semibold text-[var(--ov-muted)] px-1">About</h2>
        <div className="rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] divide-y divide-[var(--ov-divider)]">
          <button
            type="button"
            onClick={() => setSubView('formats')}
            className="w-full p-4 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)] transition-colors text-left"
          >
            <div className="flex items-center gap-3">
              <FileCheck2 size={18} className="text-[var(--ov-muted)]" />
              <div>
                <div className="text-[15px] font-medium text-[var(--ov-text)]">
                  Supported formats
                </div>
                <div className="text-[13px] text-[var(--ov-muted)]">
                  Honest capability matrix from the central registry.
                </div>
              </div>
            </div>
            <ChevronRight size={17} className="text-[var(--ov-muted)]" />
          </button>

          <button
            type="button"
            onClick={() => setSubView('android')}
            className="w-full p-4 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)] transition-colors text-left"
          >
            <div className="flex items-center gap-3">
              <FolderCode size={18} className="text-[var(--ov-muted)]" />
              <div>
                <div className="text-[15px] font-medium text-[var(--ov-text)]">
                  Android project & documentation
                </div>
                <div className="text-[13px] text-[var(--ov-muted)]">
                  Kotlin/Compose source tree and continuity files.
                </div>
              </div>
            </div>
            <ChevronRight size={17} className="text-[var(--ov-muted)]" />
          </button>

          {onOpenInstall && (
            <button
              type="button"
              onClick={onOpenInstall}
              className="w-full p-4 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)] transition-colors text-left"
            >
              <div className="flex items-center gap-3">
                <Smartphone size={18} className="text-[var(--ov-accent)]" />
                <div>
                  <div className="text-[15px] font-medium text-[var(--ov-text)]">
                    Install on mobile
                  </div>
                  <div className="text-[13px] text-[var(--ov-muted)]">
                    {isInstalled
                      ? 'Installed as a standalone app — also download the Android APK.'
                      : 'Add to home screen for offline use or download the Android APK.'}
                  </div>
                </div>
              </div>
              <ChevronRight size={17} className="text-[var(--ov-muted)]" />
            </button>
          )}

          <div className="p-4 flex items-center gap-3">
            <Info size={18} className="text-[var(--ov-muted)]" />
            <div>
              <div className="text-[15px] font-medium text-[var(--ov-text)]">ONEVIEW</div>
              <div className="text-[13px] text-[var(--ov-muted)]">
                Version 0.3.0 · Offline-first document viewer
              </div>
            </div>
          </div>
        </div>
      </section>

      <OneViewDialog
        open={confirmClear !== null}
        title={confirmClear === 'recent' ? 'Clear recent files?' : 'Clear temporary cache?'}
        onClose={() => setConfirmClear(null)}
      >
        <p className="text-[14px] text-[var(--ov-muted)] leading-relaxed">
          {confirmClear === 'recent'
            ? 'This removes all entries from your recent and saved lists in ONEVIEW. Original files on your device are not deleted.'
            : 'This removes locally cached document copies stored inside ONEVIEW. You can reopen files anytime using the picker.'}
        </p>
        <div className="mt-5 flex justify-end gap-2.5">
          <button
            type="button"
            onClick={() => setConfirmClear(null)}
            className="h-10 px-4 rounded-xl bg-[var(--ov-elevated)] text-[14px] font-medium text-[var(--ov-text)]"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => {
              if (confirmClear === 'recent') onClearRecent();
              else onClearCache();
              setConfirmClear(null);
            }}
            className="h-10 px-4 rounded-xl bg-[#EF4444] text-white text-[14px] font-medium"
          >
            Clear
          </button>
        </div>
      </OneViewDialog>
    </div>
  );
}
