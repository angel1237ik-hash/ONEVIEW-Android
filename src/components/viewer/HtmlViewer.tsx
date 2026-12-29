import React, {useEffect, useState} from 'react';
import {ShieldCheck, Code2, Eye} from 'lucide-react';
import {OneViewLoadingIndicator} from '../ui/OneViewUi';

export function HtmlViewer({blob}: {blob: Blob}) {
  const [source, setSource] = useState('');
  const [loading, setLoading] = useState(true);
  const [mode, setMode] = useState<'preview' | 'source'>('preview');

  useEffect(() => {
    let cancelled = false;
    blob.text().then((text) => {
      if (!cancelled) {
        setSource(text);
        setLoading(false);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [blob]);

  if (loading) return <OneViewLoadingIndicator label="Preparing sandboxed preview..." />;

  const cspMeta = `<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; img-src data:;">`;
  const safeSrcDoc = /<head[^>]*>/i.test(source)
    ? source.replace(/<head([^>]*)>/i, `<head$1>${cspMeta}`)
    : `${cspMeta}${source}`;

  return (
    <div className="flex flex-col h-full">
      <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)] flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-[12px] text-[var(--ov-muted)]">
          <ShieldCheck size={15} className="text-[#22C55E] shrink-0" />
          <span className="truncate">Sandboxed offline view — scripts and external requests blocked</span>
        </div>
        <div className="flex items-center gap-1 p-1 rounded-xl bg-[var(--ov-elevated)] shrink-0">
          <button
            type="button"
            onClick={() => setMode('preview')}
            className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-[12px] font-medium whitespace-nowrap ${
              mode === 'preview'
                ? 'bg-[var(--ov-surface)] text-[var(--ov-text)]'
                : 'text-[var(--ov-muted)]'
            }`}
          >
            <Eye size={13} />
            Preview
          </button>
          <button
            type="button"
            onClick={() => setMode('source')}
            className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-lg text-[12px] font-medium whitespace-nowrap ${
              mode === 'source'
                ? 'bg-[var(--ov-surface)] text-[var(--ov-text)]'
                : 'text-[var(--ov-muted)]'
            }`}
          >
            <Code2 size={13} />
            Source
          </button>
        </div>
      </div>

      <div className="flex-1 overflow-auto bg-[var(--ov-bg)] p-4">
        {mode === 'preview' ? (
          <iframe
            title="Sandboxed HTML document"
            sandbox=""
            srcDoc={safeSrcDoc}
            className="w-full h-full min-h-[480px] rounded-2xl bg-white border border-[var(--ov-divider)]"
          />
        ) : (
          <pre className="max-w-5xl mx-auto p-5 rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] text-[13px] font-mono text-[var(--ov-text)] whitespace-pre-wrap break-words">
            {source}
          </pre>
        )}
      </div>
    </div>
  );
}
