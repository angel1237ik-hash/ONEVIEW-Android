import React, {useEffect, useMemo, useState} from 'react';
import {Copy, Check, Search, WrapText, Hash, FileCode2} from 'lucide-react';
import {OneViewErrorState, OneViewLoadingIndicator} from '../ui/OneViewUi';

const MAX_TEXT_BYTES = 8 * 1024 * 1024;

function renderSafeMarkdown(source: string): React.ReactNode[] {
  const lines = source.split(/\r?\n/);
  const nodes: React.ReactNode[] = [];
  let inCode = false;
  let codeLines: string[] = [];

  const flushCode = (idx: number) => {
    if (codeLines.length === 0) return;
    nodes.push(
      <pre
        key={`code-${idx}`}
        className="my-3 p-4 rounded-xl bg-[var(--ov-elevated)] border border-[var(--ov-divider)] whitespace-pre-wrap break-words text-[13px] font-mono leading-relaxed text-[var(--ov-text)]"
      >
        <code>{codeLines.join('\n')}</code>
      </pre>
    );
    codeLines = [];
  };

  lines.forEach((line, idx) => {
    if (line.trim().startsWith('```')) {
      if (inCode) {
        flushCode(idx);
        inCode = false;
      } else {
        inCode = true;
      }
      return;
    }
    if (inCode) {
      codeLines.push(line);
      return;
    }
    if (/^###\s+/.test(line)) {
      nodes.push(
        <h3 key={idx} className="mt-5 mb-2 text-[17px] font-semibold text-[var(--ov-text)]">
          {line.replace(/^###\s+/, '')}
        </h3>
      );
    } else if (/^##\s+/.test(line)) {
      nodes.push(
        <h2 key={idx} className="mt-6 mb-2 text-[20px] font-semibold text-[var(--ov-text)]">
          {line.replace(/^##\s+/, '')}
        </h2>
      );
    } else if (/^#\s+/.test(line)) {
      nodes.push(
        <h1 key={idx} className="mt-4 mb-3 text-[26px] font-bold tracking-tight text-[var(--ov-text)]">
          {line.replace(/^#\s+/, '')}
        </h1>
      );
    } else if (/^[-*]\s+/.test(line)) {
      nodes.push(
        <li key={idx} className="ml-5 list-disc text-[15px] leading-relaxed text-[var(--ov-text)]">
          {line.replace(/^[-*]\s+/, '')}
        </li>
      );
    } else if (/^---+$/.test(line.trim())) {
      nodes.push(<hr key={idx} className="my-5 border-[var(--ov-divider)]" />);
    } else if (line.trim() === '') {
      nodes.push(<div key={idx} className="h-2.5" />);
    } else {
      nodes.push(
        <p key={idx} className="text-[15px] leading-relaxed text-[var(--ov-text)]">
          {line}
        </p>
      );
    }
  });
  flushCode(lines.length);
  return nodes;
}

export function TextViewer({
  blob,
  extension,
  immersive,
}: {
  blob: Blob;
  extension: string;
  immersive: boolean;
}) {
  const [content, setContent] = useState<string>('');
  const [truncated, setTruncated] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [wrap, setWrap] = useState(true);
  const [showNumbers, setShowNumbers] = useState(
    ['json', 'xml', 'yaml', 'yml', 'log', 'ini', 'cfg', 'conf'].includes(extension)
  );
  const [monospace, setMonospace] = useState(
    ['json', 'xml', 'yaml', 'yml', 'log', 'ini', 'cfg', 'conf'].includes(extension)
  );
  const [previewMarkdown, setPreviewMarkdown] = useState(
    extension === 'md' || extension === 'markdown'
  );
  const [copied, setCopied] = useState(false);

  const isMarkdown = extension === 'md' || extension === 'markdown';

  useEffect(() => {
    let cancelled = false;
    async function read() {
      setLoading(true);
      setError(null);
      try {
        const isLarge = blob.size > MAX_TEXT_BYTES;
        const slice = isLarge ? blob.slice(0, MAX_TEXT_BYTES) : blob;
        const raw = await slice.text();
        let display = raw;
        if (extension === 'json' && !isLarge) {
          try {
            display = JSON.stringify(JSON.parse(raw), null, 2);
          } catch {
            // Keep raw source if JSON is malformed
          }
        }
        if (!cancelled) {
          setContent(display);
          setTruncated(isLarge);
          setLoading(false);
        }
      } catch {
        if (!cancelled) {
          setError('Unable to decode this text file.');
          setLoading(false);
        }
      }
    }
    void read();
    return () => {
      cancelled = true;
    };
  }, [blob, extension]);

  const lines = useMemo(() => content.split(/\r?\n/), [content]);

  const matchCount = useMemo(() => {
    if (!query.trim()) return 0;
    const q = query.trim().toLowerCase();
    return content.toLowerCase().split(q).length - 1;
  }, [content, query]);

  const copyAll = async () => {
    try {
      await navigator.clipboard.writeText(content);
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    } catch {
      // Clipboard blocked in restricted iframe
    }
  };

  if (loading) return <OneViewLoadingIndicator label="Reading text..." />;
  if (error) return <OneViewErrorState title="Could not read file" message={error} />;

  return (
    <div className="flex flex-col h-full">
      {!immersive && (
        <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)] flex flex-wrap items-center justify-between gap-2">
          <div className="relative flex items-center flex-1 min-w-[180px] max-w-sm">
            <Search size={15} className="absolute left-3 text-[var(--ov-muted)] pointer-events-none" />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search text..."
              className="w-full h-9 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] pl-9 pr-14 text-[13px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
            />
            {query && (
              <span className="absolute right-3 text-[11px] text-[var(--ov-muted)] tabular-nums">
                {matchCount}
              </span>
            )}
          </div>

          <div className="flex items-center gap-1">
            {isMarkdown && (
              <button
                type="button"
                onClick={() => setPreviewMarkdown((v) => !v)}
                className="h-9 px-3 rounded-xl bg-[var(--ov-elevated)] text-[12px] font-medium text-[var(--ov-text)] whitespace-nowrap"
              >
                {previewMarkdown ? 'Source' : 'Formatted'}
              </button>
            )}
            <button
              type="button"
              onClick={() => setMonospace((v) => !v)}
              title="Toggle monospace"
              className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl transition-colors ${
                monospace ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]' : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
              }`}
            >
              <FileCode2 size={16} />
            </button>
            <button
              type="button"
              onClick={() => setShowNumbers((v) => !v)}
              title="Toggle line numbers"
              className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl transition-colors ${
                showNumbers ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]' : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
              }`}
            >
              <Hash size={16} />
            </button>
            <button
              type="button"
              onClick={() => setWrap((v) => !v)}
              title="Toggle line wrap"
              className={`min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl transition-colors ${
                wrap ? 'bg-[var(--ov-elevated)] text-[var(--ov-accent)]' : 'text-[var(--ov-muted)] hover:text-[var(--ov-text)]'
              }`}
            >
              <WrapText size={16} />
            </button>
            <button
              type="button"
              onClick={() => void copyAll()}
              title="Copy content"
              className="min-h-[36px] min-w-[36px] flex items-center justify-center rounded-xl text-[var(--ov-muted)] hover:text-[var(--ov-text)]"
            >
              {copied ? <Check size={16} className="text-[#22C55E]" /> : <Copy size={16} />}
            </button>
          </div>
        </div>
      )}

      {truncated && (
        <div className="px-4 py-2 text-[12px] text-[#F59E0B] bg-[#F59E0B]/10 border-b border-[var(--ov-divider)]">
          Showing first 8 MB of this large text document to keep viewing responsive.
        </div>
      )}

      <div className="flex-1 overflow-auto p-5 md:p-8 bg-[var(--ov-bg)]">
        <div className="max-w-4xl mx-auto rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] p-5 md:p-7">
          {isMarkdown && previewMarkdown && !query.trim() ? (
            <article className="max-w-none">{renderSafeMarkdown(content)}</article>
          ) : (
            <div
              className={`text-[14px] leading-relaxed text-[var(--ov-text)] ${
                monospace ? 'font-mono text-[13px]' : 'font-sans'
              } ${wrap ? 'whitespace-pre-wrap break-words' : 'whitespace-pre overflow-x-auto'}`}
            >
              {showNumbers ? (
                lines.map((line, i) => {
                  const hit =
                    query.trim() && line.toLowerCase().includes(query.trim().toLowerCase());
                  return (
                    <div
                      key={i}
                      className={`flex gap-4 ${hit ? 'bg-[var(--ov-accent)]/15 rounded' : ''}`}
                    >
                      <span className="select-none w-10 text-right shrink-0 text-[var(--ov-muted)] tabular-nums text-[12px] pt-[2px]">
                        {i + 1}
                      </span>
                      <span className="min-w-0 flex-1">{line || ' '}</span>
                    </div>
                  );
                })
              ) : query.trim() ? (
                lines.map((line, i) => {
                  const hit = line.toLowerCase().includes(query.trim().toLowerCase());
                  return (
                    <div
                      key={i}
                      className={hit ? 'bg-[var(--ov-accent)]/15 rounded px-1 -mx-1' : ''}
                    >
                      {line || ' '}
                    </div>
                  );
                })
              ) : (
                content
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
