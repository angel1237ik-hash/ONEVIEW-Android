import React, {useEffect, useMemo, useState} from 'react';
import JSZip from 'jszip';
import {Folder, File, Search, AlertTriangle} from 'lucide-react';
import {formatFileSize, sanitizeArchivePath} from '../../core/formatters';
import {OneViewErrorState, OneViewLoadingIndicator} from '../ui/OneViewUi';

type ZipEntry = {
  path: string;
  isDir: boolean;
  size: number;
  unsafePath: boolean;
};

const MAX_ENTRIES = 1000;

export function ArchiveViewer({blob}: {blob: Blob}) {
  const [entries, setEntries] = useState<ZipEntry[]>([]);
  const [capped, setCapped] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [query, setQuery] = useState('');

  useEffect(() => {
    let cancelled = false;
    async function load() {
      setLoading(true);
      setError(null);
      try {
        const zip = await JSZip.loadAsync(await blob.arrayBuffer());
        const list: ZipEntry[] = [];
        const keys = Object.keys(zip.files);
        for (const key of keys) {
          if (list.length >= MAX_ENTRIES) {
            if (!cancelled) setCapped(true);
            break;
          }
          const item = zip.files[key];
          const unsafePath = key.includes('..') || key.startsWith('/') || key.startsWith('\\');
          const dataObj = item as unknown as {_data?: {uncompressedSize?: number}};
          list.push({
            path: sanitizeArchivePath(key),
            isDir: item.dir,
            size: dataObj._data?.uncompressedSize ?? 0,
            unsafePath,
          });
        }
        if (!cancelled) {
          setEntries(list.sort((a, b) => a.path.localeCompare(b.path)));
          setLoading(false);
        }
      } catch {
        if (!cancelled) {
          setError('This archive appears corrupted or password-protected.');
          setLoading(false);
        }
      }
    }
    void load();
    return () => {
      cancelled = true;
    };
  }, [blob]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return q ? entries.filter((e) => e.path.toLowerCase().includes(q)) : entries;
  }, [entries, query]);

  if (loading) return <OneViewLoadingIndicator label="Inspecting archive..." />;
  if (error) return <OneViewErrorState title="Could not open archive" message={error} />;

  return (
    <div className="flex flex-col h-full">
      <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)] flex flex-wrap items-center justify-between gap-3">
        <div className="relative flex-1 min-w-[180px] max-w-sm">
          <Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-[var(--ov-muted)] pointer-events-none" />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search archive entries..."
            className="w-full h-9 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] pl-9 pr-3 text-[13px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
          />
        </div>
        <div className="text-[12px] text-[var(--ov-muted)] tabular-nums">
          {filtered.length} entries{capped ? ' (limit 1,000 shown)' : ''}
        </div>
      </div>

      <div className="flex-1 overflow-auto p-4 bg-[var(--ov-bg)]">
        <div className="max-w-4xl mx-auto rounded-2xl bg-[var(--ov-surface)] border border-[var(--ov-divider)] divide-y divide-[var(--ov-divider)]">
          {filtered.map((entry, idx) => (
            <div key={idx} className="flex items-center gap-3 px-4 py-2.5 text-[13px]">
              {entry.isDir ? (
                <Folder size={16} className="text-[var(--ov-muted)] shrink-0" />
              ) : (
                <File size={16} className="text-[var(--ov-accent)] shrink-0" />
              )}
              <span className="flex-1 min-w-0 truncate text-[var(--ov-text)] font-mono text-[12px]">
                {entry.path}
              </span>
              {entry.unsafePath && (
                <span className="inline-flex items-center gap-1 text-[11px] text-[#F59E0B] shrink-0">
                  <AlertTriangle size={12} />
                  Sanitized path
                </span>
              )}
              {!entry.isDir && (
                <span className="text-[12px] text-[var(--ov-muted)] tabular-nums shrink-0">
                  {formatFileSize(entry.size)}
                </span>
              )}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
