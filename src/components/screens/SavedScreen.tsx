import React from 'react';
import {Star} from 'lucide-react';
import type {DocumentRecord} from '../../core/models';
import {OneViewEmptyState, OneViewFileRow, OneViewSectionHeader} from '../ui/OneViewUi';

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
    <div className="max-w-5xl mx-auto px-5 sm:px-6 lg:px-8 py-12 md:py-14 space-y-6">
      <OneViewSectionHeader
        title="Saved"
        subtitle={
          favorites.length > 0
            ? `${favorites.length} starred ${favorites.length === 1 ? 'document' : 'documents'} pinned for quick access.`
            : 'Star any document while viewing or from its actions menu to pin it here.'
        }
      />

      {favorites.length === 0 ? (
        <OneViewEmptyState
          icon={<Star size={22} />}
          title="No saved documents yet"
          description="Your bookmarked PDFs, notes, spreadsheets, and archives will appear here instantly across sessions."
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
