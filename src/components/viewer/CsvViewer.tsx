import React, {useEffect, useMemo, useState} from 'react';
import {ArrowUpDown, Search} from 'lucide-react';
import {detectDelimiter, parseCsv} from '../../core/formatters';
import {OneViewErrorState, OneViewLoadingIndicator} from '../ui/OneViewUi';

export function CsvViewer({blob, extension}: {blob: Blob; extension: string}) {
  const [rows, setRows] = useState<string[][]>([]);
  const [truncated, setTruncated] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState('');
  const [sortCol, setSortCol] = useState<number | null>(null);
  const [sortAsc, setSortAsc] = useState(true);

  useEffect(() => {
    let cancelled = false;
    async function load() {
      setLoading(true);
      setError(null);
      try {
        const text = await blob.slice(0, 6 * 1024 * 1024).text();
        const delim = detectDelimiter(text, extension);
        const parsed = parseCsv(text, delim, 2000);
        if (!cancelled) {
          setRows(parsed.rows);
          setTruncated(parsed.truncated || blob.size > 6 * 1024 * 1024);
          setLoading(false);
        }
      } catch {
        if (!cancelled) {
          setError('Could not parse this delimited data file.');
          setLoading(false);
        }
      }
    }
    void load();
    return () => {
      cancelled = true;
    };
  }, [blob, extension]);

  const header = rows[0] ?? [];
  const dataRows = useMemo(() => {
    const body = rows.slice(1);
    const q = filter.trim().toLowerCase();
    const filtered = q
      ? body.filter((r) => r.some((cell) => cell.toLowerCase().includes(q)))
      : body;
    if (sortCol === null) return filtered;
    return [...filtered].sort((a, b) => {
      const av = a[sortCol] ?? '';
      const bv = b[sortCol] ?? '';
      const an = Number(av);
      const bn = Number(bv);
      const cmp =
        !Number.isNaN(an) && !Number.isNaN(bn) && av !== '' && bv !== ''
          ? an - bn
          : av.localeCompare(bv);
      return sortAsc ? cmp : -cmp;
    });
  }, [rows, filter, sortCol, sortAsc]);

  if (loading) return <OneViewLoadingIndicator label="Parsing table..." />;
  if (error) return <OneViewErrorState title="Could not open spreadsheet data" message={error} />;

  return (
    <div className="flex flex-col h-full">
      <div className="shrink-0 px-4 py-2.5 bg-[var(--ov-surface)] border-b border-[var(--ov-divider)] flex flex-wrap items-center justify-between gap-3">
        <div className="relative flex-1 min-w-[180px] max-w-sm">
          <Search size={15} className="absolute left-3 top-1/2 -translate-y-1/2 text-[var(--ov-muted)] pointer-events-none" />
          <input
            type="search"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
            placeholder="Filter rows..."
            className="w-full h-9 rounded-xl bg-[var(--ov-bg)] border border-[var(--ov-divider)] pl-9 pr-3 text-[13px] text-[var(--ov-text)] focus:outline-none focus:border-[var(--ov-accent)]"
          />
        </div>
        <div className="text-[12px] text-[var(--ov-muted)] tabular-nums">
          {dataRows.length} rows · {header.length} columns
          {truncated ? ' (capped at 2,000 rows)' : ''}
        </div>
      </div>

      <div className="flex-1 overflow-auto bg-[var(--ov-bg)] p-4">
        <div className="inline-block min-w-full align-middle rounded-2xl border border-[var(--ov-divider)] bg-[var(--ov-surface)] overflow-hidden">
          <table className="min-w-full border-collapse text-[13px]">
            <thead className="sticky top-0 bg-[var(--ov-elevated)] z-10">
              <tr>
                <th className="px-3 py-2.5 text-left font-medium text-[var(--ov-muted)] border-b border-r border-[var(--ov-divider)] w-12 tabular-nums">
                  #
                </th>
                {header.map((col, idx) => (
                  <th
                    key={idx}
                    className="px-3.5 py-2.5 text-left font-semibold text-[var(--ov-text)] border-b border-r last:border-r-0 border-[var(--ov-divider)] whitespace-nowrap"
                  >
                    <button
                      type="button"
                      onClick={() => {
                        if (sortCol === idx) setSortAsc((a) => !a);
                        else {
                          setSortCol(idx);
                          setSortAsc(true);
                        }
                      }}
                      className="inline-flex items-center gap-1.5 hover:text-[var(--ov-accent)]"
                    >
                      <span>{col || `Col ${idx + 1}`}</span>
                      <ArrowUpDown size={13} className="text-[var(--ov-muted)]" />
                    </button>
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {dataRows.map((row, rIdx) => (
                <tr key={rIdx} className="hover:bg-[var(--ov-elevated)]/50">
                  <td className="px-3 py-2 text-[var(--ov-muted)] border-b border-r border-[var(--ov-divider)] tabular-nums">
                    {rIdx + 1}
                  </td>
                  {header.map((_, cIdx) => (
                    <td
                      key={cIdx}
                      className="px-3.5 py-2 text-[var(--ov-text)] border-b border-r last:border-r-0 border-[var(--ov-divider)] whitespace-nowrap tabular-nums"
                    >
                      {row[cIdx] ?? ''}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
