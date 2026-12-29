import type {AppPreferences, DocumentRecord} from './models';

const DB_NAME = 'oneview_local_store';
const DB_VERSION = 1;
const STORE_BLOBS = 'document_blobs';
const STORE_META = 'document_meta';
const PREFS_KEY = 'oneview_preferences_v1';

export const DEFAULT_PREFERENCES: AppPreferences = {
  theme: 'dark',
  accent: 'blue',
  textScale: 'default',
  rememberReadingPosition: true,
  defaultViewMode: 'list',
};

const MAX_PERSISTED_BLOB_BYTES = 25 * 1024 * 1024; // 25 MB safety limit per cached file

export function loadPreferences(): AppPreferences {
  try {
    const raw = localStorage.getItem(PREFS_KEY);
    if (!raw) return DEFAULT_PREFERENCES;
    const parsed = JSON.parse(raw) as Partial<AppPreferences>;
    return {
      theme: parsed.theme === 'light' || parsed.theme === 'system' || parsed.theme === 'dark' ? parsed.theme : 'dark',
      accent: parsed.accent === 'violet' ? 'violet' : 'blue',
      textScale:
        parsed.textScale === 'compact' || parsed.textScale === 'large' ? parsed.textScale : 'default',
      rememberReadingPosition: parsed.rememberReadingPosition !== false,
      defaultViewMode: parsed.defaultViewMode === 'grid' ? 'grid' : 'list',
    };
  } catch {
    return DEFAULT_PREFERENCES;
  }
}

export function savePreferences(prefs: AppPreferences): void {
  try {
    localStorage.setItem(PREFS_KEY, JSON.stringify(prefs));
  } catch {
    // Ignore storage quota errors gracefully
  }
}

function openDatabase(): Promise<IDBDatabase> {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(STORE_BLOBS)) {
        db.createObjectStore(STORE_BLOBS);
      }
      if (!db.objectStoreNames.contains(STORE_META)) {
        db.createObjectStore(STORE_META, {keyPath: 'id'});
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

export async function persistDocumentRecord(record: DocumentRecord, file?: File): Promise<boolean> {
  let blobSaved = record.hasLocalBlob;
  try {
    const db = await openDatabase();
    if (file && file.size <= MAX_PERSISTED_BLOB_BYTES) {
      await new Promise<void>((resolve, reject) => {
        const tx = db.transaction(STORE_BLOBS, 'readwrite');
        tx.objectStore(STORE_BLOBS).put(file, record.id);
        tx.oncomplete = () => resolve();
        tx.onerror = () => reject(tx.error);
      });
      blobSaved = true;
    }
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction(STORE_META, 'readwrite');
      tx.objectStore(STORE_META).put({...record, hasLocalBlob: blobSaved});
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    return false;
  }
  return blobSaved;
}

export async function loadAllDocumentRecords(): Promise<DocumentRecord[]> {
  try {
    const db = await openDatabase();
    const rows = await new Promise<DocumentRecord[]>((resolve, reject) => {
      const tx = db.transaction(STORE_META, 'readonly');
      const req = tx.objectStore(STORE_META).getAll();
      req.onsuccess = () => resolve((req.result as DocumentRecord[]) ?? []);
      req.onerror = () => reject(req.error);
    });
    db.close();
    return rows.sort((a, b) => b.lastOpenedAt - a.lastOpenedAt);
  } catch {
    return [];
  }
}

export async function loadDocumentBlob(id: string): Promise<Blob | null> {
  try {
    const db = await openDatabase();
    const blob = await new Promise<Blob | null>((resolve, reject) => {
      const tx = db.transaction(STORE_BLOBS, 'readonly');
      const req = tx.objectStore(STORE_BLOBS).get(id);
      req.onsuccess = () => resolve((req.result as Blob) ?? null);
      req.onerror = () => reject(req.error);
    });
    db.close();
    return blob;
  } catch {
    return null;
  }
}

export async function deleteDocumentRecord(id: string): Promise<void> {
  try {
    const db = await openDatabase();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction([STORE_META, STORE_BLOBS], 'readwrite');
      tx.objectStore(STORE_META).delete(id);
      tx.objectStore(STORE_BLOBS).delete(id);
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Graceful no-op
  }
}

export async function clearAllDocuments(): Promise<void> {
  try {
    const db = await openDatabase();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction([STORE_META, STORE_BLOBS], 'readwrite');
      tx.objectStore(STORE_META).clear();
      tx.objectStore(STORE_BLOBS).clear();
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Graceful no-op
  }
}

export async function clearCachedBlobsOnly(): Promise<void> {
  try {
    const db = await openDatabase();
    const records = await loadAllDocumentRecords();
    await new Promise<void>((resolve, reject) => {
      const tx = db.transaction([STORE_META, STORE_BLOBS], 'readwrite');
      tx.objectStore(STORE_BLOBS).clear();
      const metaStore = tx.objectStore(STORE_META);
      records.forEach((rec) => metaStore.put({...rec, hasLocalBlob: false}));
      tx.oncomplete = () => resolve();
      tx.onerror = () => reject(tx.error);
    });
    db.close();
  } catch {
    // Graceful no-op
  }
}
