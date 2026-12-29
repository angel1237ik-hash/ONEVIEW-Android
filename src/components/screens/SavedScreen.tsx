import React from 'react';
import {Star} from 'lucide-react';
import type {DocumentRecord} from '../../core/models';
import {OneViewEmptyState, OneViewFileRow} from '../ui/OneViewUi';

type Props = {
  docs: DocumentRecord[];
  onOpenDoc: (doc: DocumentRecord) => void;
  onDocMenu: (doc: DocumentRecord, e: React.MouseEvent) => void;
  onToggleFavorite: (doc: DocumentRecord, e: React.MouseEvent) => void;
  onOpenPicker: () => void;
};

export function SavedScreen({
  docs,
  onOpenDoc,
  onDocMenu,
  onToggleFavorite,
  onOpenPicker,
}: Props) {
  const favorites = docs.filter((d) => d.isFavorite);

  return (
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-10 py-6 md:py-8 space-y-6">
      <header>
        <h1 className="text-[26px] font-bold tracking-tight text-[var(--ov-text)]">Saved</h1>
        <p className="mt-1 text-[14px] text-[var(--ov-muted)]">
          Documents you starred for quick access.
        </p>
      </header>

      {favorites.length === 0 ? (
        <OneViewEmptyState
          icon={<Star size={22} />}
          title="No saved documents"
          description="Star any document while viewing or from the file menu to keep it here."
          actionLabel="Open a file"
          onAction={onOpenPicker}
        />
      ) : (
        <div className="space-y-2.5">
          {favorites.map((doc) => (
            <OneViewFileRow
              key={doc.id}
              doc={doc}
              onOpen={() => onOpenDoc(doc)}
              onMenu={(e) => onDocMenu(doc, e)}
              onToggleFavorite={(e) => onToggleFavorite(doc, e)}
            />
          ))}
        </div>
      )}
    </div>
  );
}
