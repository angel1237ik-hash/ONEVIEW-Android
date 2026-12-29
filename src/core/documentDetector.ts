import {
  findFormatByExtension,
  findFormatById,
  findFormatByMime,
} from './formatRegistry';
import type {DocumentCategory, EngineId, FormatDefinition} from './models';

export type DetectionResult = {
  extension: string;
  declaredMime: string;
  detectedMime: string;
  signatureLabel: string;
  format?: FormatDefinition;
  category: DocumentCategory;
  engine: EngineId;
  capabilityLevel: 0 | 1 | 2 | 3 | 4 | 5;
  mismatchedExtension: boolean;
};

function matches(bytes: Uint8Array, sig: number[], offset = 0): boolean {
  if (bytes.length < offset + sig.length) return false;
  return sig.every((b, idx) => bytes[offset + idx] === b);
}

function bytesToAscii(bytes: Uint8Array, start = 0, len = 8): string {
  const end = Math.min(bytes.length, start + len);
  let out = '';
  for (let i = start; i < end; i++) {
    out += String.fromCharCode(bytes[i]);
  }
  return out;
}

function sniffSignature(bytes: Uint8Array): {mime: string; label: string} | null {
  if (bytes.length === 0) return null;

  // PDF: %PDF-
  if (matches(bytes, [0x25, 0x50, 0x44, 0x46, 0x2d])) {
    return {mime: 'application/pdf', label: 'PDF (%PDF-)'};
  }
  // PNG
  if (matches(bytes, [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])) {
    return {mime: 'image/png', label: 'PNG image'};
  }
  // JPEG
  if (matches(bytes, [0xff, 0xd8, 0xff])) {
    return {mime: 'image/jpeg', label: 'JPEG image'};
  }
  // GIF
  if (bytesToAscii(bytes, 0, 6) === 'GIF87a' || bytesToAscii(bytes, 0, 6) === 'GIF89a') {
    return {mime: 'image/gif', label: 'GIF image'};
  }
  // WEBP
  if (bytesToAscii(bytes, 0, 4) === 'RIFF' && bytesToAscii(bytes, 8, 4) === 'WEBP') {
    return {mime: 'image/webp', label: 'WebP image'};
  }
  // BMP
  if (matches(bytes, [0x42, 0x4d])) {
    return {mime: 'image/bmp', label: 'BMP image'};
  }
  // TIFF
  if (matches(bytes, [0x49, 0x49, 0x2a, 0x00]) || matches(bytes, [0x4d, 0x4d, 0x00, 0x2a])) {
    return {mime: 'image/tiff', label: 'TIFF image'};
  }
  // ZIP / OOXML / EPUB / ODF
  if (matches(bytes, [0x50, 0x4b, 0x03, 0x04]) || matches(bytes, [0x50, 0x4b, 0x05, 0x06])) {
    return {mime: 'application/zip', label: 'ZIP container (PK)'};
  }
  // OLE2 Compound File (DOC/XLS/PPT legacy)
  if (matches(bytes, [0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1])) {
    return {mime: 'application/x-ole-storage', label: 'OLE2 legacy Office'};
  }
  // RAR
  if (matches(bytes, [0x52, 0x61, 0x72, 0x21, 0x1a, 0x07])) {
    return {mime: 'application/vnd.rar', label: 'RAR archive'};
  }
  // 7z
  if (matches(bytes, [0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c])) {
    return {mime: 'application/x-7z-compressed', label: '7-Zip archive'};
  }
  // GZIP
  if (matches(bytes, [0x1f, 0x8b])) {
    return {mime: 'application/gzip', label: 'GZIP stream'};
  }

  return null;
}

function isLikelyPlainText(bytes: Uint8Array): boolean {
  if (bytes.length === 0) return true;
  const sample = bytes.subarray(0, Math.min(bytes.length, 512));
  let suspicious = 0;
  for (let i = 0; i < sample.length; i++) {
    const b = sample[i];
    if (b === 0) return false;
    if (b < 0x09 || (b > 0x0d && b < 0x20)) suspicious++;
  }
  return suspicious / sample.length < 0.05;
}

export async function detectDocument(file: File): Promise<DetectionResult> {
  const parts = file.name.split('.');
  const extension = parts.length > 1 ? parts[parts.length - 1].toLowerCase() : '';
  const declaredMime = (file.type || '').toLowerCase();

  const headerSlice = file.slice(0, 64);
  const headerBuf = await headerSlice.arrayBuffer();
  const headerBytes = new Uint8Array(headerBuf);
  const sniff = sniffSignature(headerBytes);

  const byExt = findFormatByExtension(extension);
  const byDeclaredMime = findFormatByMime(declaredMime);
  const bySniffMime = sniff ? findFormatByMime(sniff.mime) : undefined;

  let resolvedFormat: FormatDefinition | undefined;
  let signatureLabel = sniff?.label ?? 'No binary signature match';
  let mismatchedExtension = false;

  if (sniff?.mime === 'application/pdf') {
    resolvedFormat = findFormatById('pdf');
    mismatchedExtension = Boolean(extension && extension !== 'pdf');
  } else if (sniff?.mime.startsWith('image/')) {
    if (sniff.mime === 'image/tiff') {
      resolvedFormat = findFormatById('specialized_image_pending');
    } else {
      resolvedFormat = findFormatById('raster_image');
    }
    if (byExt && byExt.category !== 'image') mismatchedExtension = true;
  } else if (sniff?.mime === 'application/zip') {
    // Disambiguate ZIP-based containers (DOCX/XLSX/PPTX/EPUB/ODF vs real ZIP/CBZ)
    if (byExt && ['word', 'spreadsheet', 'presentation', 'ebook'].includes(byExt.category)) {
      resolvedFormat = byExt;
      signatureLabel = `ZIP container (${byExt.label})`;
    } else if (byDeclaredMime && ['word', 'spreadsheet', 'presentation', 'ebook'].includes(byDeclaredMime.category)) {
      resolvedFormat = byDeclaredMime;
      signatureLabel = `ZIP container (${byDeclaredMime.label})`;
    } else {
      resolvedFormat = findFormatById('zip_archive');
    }
  } else if (sniff?.mime === 'application/x-ole-storage') {
    resolvedFormat = byExt ?? byDeclaredMime ?? findFormatById('ms_word');
  } else {
    resolvedFormat = byExt ?? byDeclaredMime ?? bySniffMime;
    if (!resolvedFormat && isLikelyPlainText(headerBytes)) {
      resolvedFormat = findFormatById('plain_text');
      signatureLabel = 'Plain text heuristic (UTF-8)';
    }
  }

  return {
    extension,
    declaredMime: declaredMime || 'unknown',
    detectedMime: sniff?.mime || byDeclaredMime?.mimeTypes[0] || resolvedFormat?.mimeTypes[0] || 'application/octet-stream',
    signatureLabel,
    format: resolvedFormat,
    category: resolvedFormat?.category ?? 'other',
    engine: resolvedFormat?.engine ?? 'unsupported',
    capabilityLevel: resolvedFormat?.level ?? 0,
    mismatchedExtension,
  };
}
