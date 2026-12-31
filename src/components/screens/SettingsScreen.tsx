import React, {useMemo, useState} from 'react';
import {
  ChevronRight,
  Trash2,
  ShieldCheck,
  Info,
  Smartphone,
  Download,
  ExternalLink,
  CheckCircle2,
  Clock,
} from 'lucide-react';
import type {
  AccentChoice,
  AppPreferences,
  TextScaleChoice,
  ThemeMode,
} from '../../core/models';
import {FORMAT_REGISTRY} from '../../core/formatRegistry';
import {OneViewDialog, OneViewSearchBar, OneViewSectionHeader} from '../ui/OneViewUi';
import {
  DIRECT_APK_RELEASE_URL,
  VERIFIED_ACTIONS_RUN_URL,
} from '../ui/InstallAppModal';

const VERIFIED_RUNTIME_RUN_URL =
  'https://github.com/angel1237ik-hash/ONEVIEW-Android/actions/runs/52792307162';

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
├── PDF_PERFORMANCE_REPORT.md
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
  const [confirmClear, setConfirmClear] = useState<'recent' | 'cache' | null>(null);
  const [formatQuery, setFormatQuery] = useState('');
  const [formatFilter, setFormatFilter] = useState<'all' | 'active' | 'planned'>('all');

  const activeCount = useMemo(
    () => FORMAT_REGISTRY.filter((f) => f.level > 0).length,
    []
  );

  const visibleFormats = useMemo(() => {
    const q = formatQuery.trim().toLowerCase();
    return FORMAT_REGISTRY.filter((fmt) => {
      if (formatFilter === 'active' && fmt.level === 0) return false;
      if (formatFilter === 'planned' && fmt.level > 0) return false;
      if (!q) return true;
      return (
        fmt.label.toLowerCase().includes(q) ||
        fmt.extensions.some((e) => e.toLowerCase().includes(q)) ||
        fmt.knownLimitations.toLowerCase().includes(q)
      );
    });
  }, [formatFilter, formatQuery]);

  return (
    <>
      {/* Preferences, Documents, Privacy & About */}
      <section
        id="settings"
        aria-label="Settings and privacy"
        className="border-t border-[var(--ov-divider)]"
      >
        <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-12 md:py-14 space-y-8">
          <OneViewSectionHeader
            title="Settings & privacy"
            subtitle="Customize appearance, manage local document history, and review how ONEVIEW protects your files."
          />

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
            {/* Appearance Card */}
            <div className="space-y-3">
              <h3 className="text-[13px] font-semibold text-[var(--ov-muted)] uppercase tracking-wider px-1">
                Appearance
              </h3>
              <div className="ov-card rounded-2xl divide-y divide-[var(--ov-divider)]">
                <div className="p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div>
                    <div className="text-[15px] font-semibold text-[var(--ov-text)]">Theme</div>
                    <div className="text-[13px] text-[var(--ov-muted)]">
                      Choose dark, light, or match system.
                    </div>
                  </div>
                  <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)] self-start sm:self-auto">
                    {(['system', 'light', 'dark'] as ThemeMode[]).map((mode) => (
                      <button
                        key={mode}
                        type="button"
                        aria-pressed={prefs.theme === mode}
                        onClick={() => onUpdatePrefs({...prefs, theme: mode})}
                        className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-all whitespace-nowrap ${
                          prefs.theme === mode
                            ? 'bg-[var(--ov-surface)] text-[var(--ov-text)] shadow-xs'
                            : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
                        }`}
                      >
                        {mode}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="p-4 sm:p-5 flex items-center justify-between gap-3">
                  <div>
                    <div className="text-[15px] font-semibold text-[var(--ov-text)]">
                      Accent color
                    </div>
                    <div className="text-[13px] text-[var(--ov-muted)]">
                      Primary buttons and active controls.
                    </div>
                  </div>
                  <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)]">
                    {(['blue', 'violet'] as AccentChoice[]).map((acc) => (
                      <button
                        key={acc}
                        type="button"
                        aria-pressed={prefs.accent === acc}
                        onClick={() => onUpdatePrefs({...prefs, accent: acc})}
                        className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-all whitespace-nowrap ${
                          prefs.accent === acc
                            ? 'bg-[var(--ov-surface)] text-[var(--ov-text)] shadow-xs'
                            : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
                        }`}
                      >
                        {acc}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
                  <div>
                    <div className="text-[15px] font-semibold text-[var(--ov-text)]">
                      Text size
                    </div>
                    <div className="text-[13px] text-[var(--ov-muted)]">
                      Applies across lists and interface copy.
                    </div>
                  </div>
                  <div className="flex items-center p-1 rounded-xl bg-[var(--ov-elevated)] self-start sm:self-auto">
                    {(['compact', 'default', 'large'] as TextScaleChoice[]).map((scale) => (
                      <button
                        key={scale}
                        type="button"
                        aria-pressed={prefs.textScale === scale}
                        onClick={() => onUpdatePrefs({...prefs, textScale: scale})}
                        className={`h-8 px-3 rounded-lg text-[13px] font-medium capitalize transition-all whitespace-nowrap ${
                          prefs.textScale === scale
                            ? 'bg-[var(--ov-surface)] text-[var(--ov-text)] shadow-xs'
                            : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
                        }`}
                      >
                        {scale}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            </div>

            {/* Documents & Storage Card */}
            <div className="space-y-3">
              <h3 className="text-[13px] font-semibold text-[var(--ov-muted)] uppercase tracking-wider px-1">
                Documents & storage
              </h3>
              <div className="ov-card rounded-2xl divide-y divide-[var(--ov-divider)]">
                <div className="p-4 sm:p-5 flex items-center justify-between gap-3">
                  <div>
                    <div className="text-[15px] font-semibold text-[var(--ov-text)]">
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
                        : 'bg-[var(--ov-elevated)] border border-[var(--ov-divider-strong)]'
                    }`}
                  >
                    <span
                      className={`block w-5 h-5 rounded-full bg-white shadow-xs transition-transform ${
                        prefs.rememberReadingPosition ? 'translate-x-5' : 'translate-x-0'
                      }`}
                    />
                  </button>
                </div>

                <button
                  type="button"
                  onClick={() => setConfirmClear('recent')}
                  className="w-full p-4 sm:p-5 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)]/70 transition-colors text-left"
                >
                  <div className="flex items-center gap-3">
                    <Trash2 size={18} className="text-[var(--ov-muted)] shrink-0" />
                    <div>
                      <div className="text-[15px] font-semibold text-[var(--ov-text)]">
                        Clear recent files
                      </div>
                      <div className="text-[13px] text-[var(--ov-muted)] tabular-nums">
                        {docCount} recorded {docCount === 1 ? 'document' : 'documents'}
                      </div>
                    </div>
                  </div>
                  <ChevronRight size={17} className="text-[var(--ov-muted)] shrink-0" />
                </button>

                <button
                  type="button"
                  onClick={() => setConfirmClear('cache')}
                  className="w-full p-4 sm:p-5 flex items-center justify-between gap-3 hover:bg-[var(--ov-elevated)]/70 transition-colors text-left"
                >
                  <div className="flex items-center gap-3">
                    <Trash2 size={18} className="text-[var(--ov-muted)] shrink-0" />
                    <div>
                      <div className="text-[15px] font-semibold text-[var(--ov-text)]">
                        Clear temporary file cache
                      </div>
                      <div className="text-[13px] text-[var(--ov-muted)]">
                        Removes locally cached copies while keeping history metadata.
                      </div>
                    </div>
                  </div>
                  <ChevronRight size={17} className="text-[var(--ov-muted)] shrink-0" />
                </button>
              </div>
            </div>
          </div>

          {/* Privacy & Install Strip */}
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
            <div className="lg:col-span-7 ov-card rounded-2xl p-5 flex items-start gap-3.5">
              <div className="w-10 h-10 rounded-xl bg-[#16A34A]/12 text-[var(--color-ov-success)] flex items-center justify-center shrink-0">
                <ShieldCheck size={20} />
              </div>
              <div className="space-y-1">
                <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">
                  Local-first privacy
                </h3>
                <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
                  All documents opened in ONEVIEW are processed locally on your device. No files are
                  uploaded to external servers, no passwords are saved, and HTML previews run inside
                  a restricted offline sandbox.
                </p>
              </div>
            </div>

            <div className="lg:col-span-5 ov-card rounded-2xl p-5 flex flex-col justify-between gap-3">
              <div className="flex items-start gap-3">
                <div className="w-10 h-10 rounded-xl bg-[var(--ov-accent-soft)] text-[var(--ov-accent)] flex items-center justify-center shrink-0">
                  <Info size={19} />
                </div>
                <div>
                  <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">ONEVIEW</h3>
                  <p className="text-[13px] text-[var(--ov-muted)]">
                    Version 0.3.0 · Offline-first document viewer
                  </p>
                </div>
              </div>
              {onOpenInstall && (
                <button
                  type="button"
                  onClick={onOpenInstall}
                  className="h-10 px-4 rounded-xl bg-[var(--ov-elevated)] hover:bg-[var(--ov-accent-soft)] hover:text-[var(--ov-accent)] text-[13px] font-semibold text-[var(--ov-text)] inline-flex items-center justify-center gap-2 transition-colors w-full"
                >
                  <Smartphone size={16} />
                  <span>{isInstalled ? 'App installed · Get APK' : 'Install on mobile'}</span>
                </button>
              )}
            </div>
          </div>
        </div>
      </section>

      {/* Supported Formats Matrix — directly visible in continuous vertical flow */}
      <section
        id="formats"
        aria-label="Supported formats"
        className="border-t border-[var(--ov-divider)]"
      >
        <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-12 md:py-14 space-y-6">
          <OneViewSectionHeader
            title="Supported formats"
            subtitle={`${activeCount} of ${FORMAT_REGISTRY.length} format groups active in this build (read-only). Honest capability status from the central registry.`}
          />

          <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
            <div className="flex-1">
              <OneViewSearchBar
                value={formatQuery}
                onChange={setFormatQuery}
                placeholder="Search formats or extensions (e.g. pdf, csv, epub)..."
              />
            </div>
            <div
              className="flex flex-wrap items-center p-1 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] self-start sm:self-auto"
              role="group"
              aria-label="Filter format status"
            >
              {(['all', 'active', 'planned'] as const).map((status) => (
                <button
                  key={status}
                  type="button"
                  aria-pressed={formatFilter === status}
                  onClick={() => setFormatFilter(status)}
                  className={`h-9 px-3.5 rounded-xl text-[13px] font-medium capitalize transition-all whitespace-nowrap ${
                    formatFilter === status
                      ? 'bg-[var(--ov-accent)] text-white'
                      : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
                  }`}
                >
                  {status}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-3.5">
            {visibleFormats.map((fmt) => {
              const active = fmt.level > 0;
              return (
                <div
                  key={fmt.id}
                  className="ov-card rounded-2xl p-5 space-y-2.5 flex flex-col justify-between"
                >
                  <div className="space-y-2">
                    <div className="flex items-start justify-between gap-3">
                      <h3 className="text-[15px] font-semibold text-[var(--ov-text)] leading-snug">
                        {fmt.label}
                      </h3>
                      <span
                        className={`inline-flex items-center gap-1 text-[12px] font-semibold shrink-0 tabular-nums ${
                          active
                            ? 'text-[var(--color-ov-success)]'
                            : 'text-[var(--ov-muted)]'
                        }`}
                      >
                        {active ? <CheckCircle2 size={13} /> : <Clock size={13} />}
                        <span>Level {fmt.level}</span>
                      </span>
                    </div>

                    <div className="text-[12px] text-[var(--ov-muted)] font-mono leading-relaxed break-words">
                      {fmt.extensions.map((e) => `.${e}`).join(' ')}
                    </div>

                    <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
                      {fmt.knownLimitations}
                    </p>
                  </div>

                  <div className="pt-2 border-t border-[var(--ov-divider)] flex flex-wrap items-center gap-x-2 gap-y-0.5 text-[12px] text-[var(--ov-muted)]">
                    <span>{active ? 'Offline read-only' : 'Planned'}</span>
                    <span aria-hidden="true">·</span>
                    <span>{fmt.searchSupported ? 'Searchable' : 'No text search'}</span>
                    {fmt.passwordSupported && (
                      <>
                        <span aria-hidden="true">·</span>
                        <span>Password prompt</span>
                      </>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* Android Project & Continuity Docs — directly visible in continuous vertical flow */}
      <section
        id="android"
        aria-label="Android project and documentation"
        className="border-t border-[var(--ov-divider)]"
      >
        <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-12 md:py-14 space-y-6">
          <OneViewSectionHeader
            title="Android project & docs"
            subtitle="Native Kotlin/Jetpack Compose repository structure, verified GitHub Actions checks, and direct APK download."
          />

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-5">
            <div className="lg:col-span-5 space-y-4">
              <div className="ov-card rounded-2xl p-5 space-y-3">
                <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">
                  Verified Android CI
                </h3>
                <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
                  Native Kotlin compilation, unit tests, Android Lint, APK/AAB validation, and headless Android 14 (API 34) emulator runtime tests pass automatically in GitHub Actions.
                </p>
                <div className="space-y-2 pt-1 text-[13px]">
                  <a
                    href={VERIFIED_ACTIONS_RUN_URL}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="flex items-center justify-between gap-2 py-2 px-3 rounded-xl bg-[var(--ov-elevated)] hover:bg-[var(--ov-accent-soft)] text-[var(--ov-text)] hover:text-[var(--ov-accent)] transition-colors"
                  >
                    <span className="font-medium">Build &amp; Lint · Run #52792307134</span>
                    <ExternalLink size={14} className="shrink-0" />
                  </a>
                  <a
                    href={VERIFIED_RUNTIME_RUN_URL}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="flex items-center justify-between gap-2 py-2 px-3 rounded-xl bg-[var(--ov-elevated)] hover:bg-[var(--ov-accent-soft)] text-[var(--ov-text)] hover:text-[var(--ov-accent)] transition-colors"
                  >
                    <span className="font-medium">Emulator &amp; Release · Run #52792307162</span>
                    <ExternalLink size={14} className="shrink-0" />
                  </a>
                </div>
              </div>

              <div className="ov-card rounded-2xl p-5 space-y-3">
                <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">
                  Direct Android APK
                </h3>
                <p className="text-[13px] text-[var(--ov-muted)] leading-relaxed">
                  Download the latest debug APK (~20 MB) directly with no GitHub login or unzipping needed.
                </p>
                <a
                  href={DIRECT_APK_RELEASE_URL}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="h-11 px-4 rounded-xl bg-[var(--ov-accent)] text-white text-[14px] font-semibold inline-flex items-center justify-center gap-2 hover:opacity-92 transition-opacity w-full"
                >
                  <Download size={16} />
                  <span>Download Android APK</span>
                </a>
              </div>
            </div>

            <div className="lg:col-span-7 ov-card rounded-2xl p-5 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-[15px] font-semibold text-[var(--ov-text)]">
                  Repository structure
                </h3>
                <span className="text-[12px] font-mono text-[var(--ov-muted)]">
                  /android &amp; /documentation
                </span>
              </div>
              <pre className="p-4 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] text-[11.5px] sm:text-[12px] font-mono text-[var(--ov-text)] whitespace-pre-wrap break-words leading-relaxed">
                {ANDROID_TREE_SUMMARY}
              </pre>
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
            className="h-10 px-4 rounded-xl bg-[var(--ov-elevated)] text-[14px] font-medium text-[var(--ov-text)] hover:opacity-90 transition-opacity"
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
            className="h-10 px-4 rounded-xl bg-[#EF4444] text-white text-[14px] font-semibold hover:opacity-90 transition-opacity"
          >
            Clear
          </button>
        </div>
      </OneViewDialog>
    </>
  );
}
