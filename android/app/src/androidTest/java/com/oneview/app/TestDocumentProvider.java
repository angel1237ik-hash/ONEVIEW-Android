package com.oneview.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java test-only ContentProvider merged strictly into the androidTest APK.
 * Written in pure Java (zero Kotlin stdlib references) because Android hosts
 * androidTest providers inside the com.oneview.app.test process, which does not
 * bundle kotlin-stdlib from the target APK.
 */
public class TestDocumentProvider extends ContentProvider {

    public static final String AUTHORITY = "com.oneview.app.test.documents";

    public static Uri uriFor(String name, String query) {
        Uri.Builder builder = new Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(name);
        if (query != null && !query.trim().isEmpty()) {
            builder.encodedQuery(query);
        }
        return builder.build();
    }

    public static Uri uriFor(String name) {
        return uriFor(name, null);
    }

    private synchronized File ensureGeneratedFile(String name) throws IOException {
        Context ctx = getContext();
        if (ctx == null) {
            throw new IllegalStateException("ContentProvider context is null");
        }
        File dir = new File(ctx.getCacheDir(), "qa_generated_docs");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("Unable to create qa_generated_docs cache dir");
        }
        File file = new File(dir, name);
        if (file.exists() && (file.length() > 0L || "empty.pdf".equals(name) || "empty.bin".equals(name))) {
            return file;
        }

        switch (name) {
            case "generated_sample.pdf":
            case "no_extension_pdf":
            case "wrong_mime_pdf.bin":
            case "nonseekable_pipe.pdf":
                writePdf(file, Arrays.asList(new int[]{595, 842}, new int[]{595, 842}), "ONEVIEW Runtime PDF Test");
                break;

            case "pdf_10pages.pdf": {
                List<int[]> pages = new ArrayList<>(10);
                for (int i = 0; i < 10; i++) pages.add(new int[]{595, 842});
                writePdf(file, pages, "ONEVIEW 10-Page PDF");
                break;
            }

            case "pdf_landscape.pdf":
                writePdf(file, Arrays.asList(new int[]{842, 595}, new int[]{842, 595}), "ONEVIEW Landscape PDF");
                break;

            case "pdf_mixed_sizes.pdf":
                writePdf(file, Arrays.asList(new int[]{595, 842}, new int[]{842, 595}, new int[]{420, 600}), "ONEVIEW Mixed Sizes");
                break;

            case "corrupt.pdf":
                writeBytes(file, "%PDF-1.7\nNOT A VALID PDF BODY\n%%EOF".getBytes(StandardCharsets.US_ASCII));
                break;

            case "truncated.pdf": {
                File valid = ensureGeneratedFile("generated_sample.pdf");
                byte[] all = readAllBytes(valid);
                int len = Math.min(128, all.length);
                writeBytes(file, Arrays.copyOf(all, len));
                break;
            }

            case "empty.pdf":
                writeBytes(file, new byte[0]);
                break;

            case "generated_image.png": {
                Bitmap bmp = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(bmp);
                c.drawColor(Color.parseColor("#0B0F1A"));
                Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                circlePaint.setColor(Color.parseColor("#3B82F6"));
                c.drawCircle(320f, 240f, 150f, circlePaint);
                Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                textPaint.setColor(Color.WHITE);
                textPaint.setTextSize(36f);
                textPaint.setTextAlign(Paint.Align.CENTER);
                c.drawText("ONEVIEW PNG", 320f, 252f, textPaint);
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                } finally {
                    bmp.recycle();
                }
                break;
            }

            case "corrupt.png":
                writeBytes(file, new byte[]{
                        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                        (byte) 0xFF, (byte) 0xFE
                });
                break;

            case "valid.json":
                writeBytes(
                        file,
                        "{\"app\":\"ONEVIEW\",\"version\":\"0.3.0\",\"offline\":true,\"permissions\":0,\"formats\":[\"pdf\",\"docx\",\"xlsx\",\"pptx\",\"epub\",\"csv\",\"json\"]}"
                                .getBytes(StandardCharsets.UTF_8)
                );
                break;

            default: {
                String assetName = name.toLowerCase(Locale.ROOT).endsWith(".gz") ? (name + ".bin") : name;
                // Fonts of the device itself, so that no font has to be added to the project.
                try (InputStream in = name.startsWith("system_") ? new java.io.FileInputStream("/system/fonts/" + name.substring(7)) : ctx.getAssets().open("fixtures/" + assetName);
                     FileOutputStream out = new FileOutputStream(file)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                break;
            }
        }
        return file;
    }

    private static void writePdf(File file, List<int[]> pages, String label) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            for (int idx = 0; idx < pages.size(); idx++) {
                int w = pages.get(idx)[0];
                int h = pages.get(idx)[1];
                PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(w, h, idx + 1).create();
                PdfDocument.Page page = doc.startPage(info);
                Canvas c = page.getCanvas();
                c.drawColor(Color.WHITE);

                Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                titlePaint.setColor(Color.parseColor("#0B0F1A"));
                titlePaint.setTextSize(26f);
                titlePaint.setFakeBoldText(true);

                Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                bodyPaint.setColor(Color.parseColor("#334155"));
                bodyPaint.setTextSize(18f);

                c.drawText(label, 40f, 84f, titlePaint);
                c.drawText("Page " + (idx + 1) + " of " + pages.size() + " (" + w + "x" + h + " pt)", 40f, 126f, bodyPaint);

                Paint accent = new Paint();
                int mod = idx % 3;
                accent.setColor(Color.parseColor(mod == 0 ? "#2563EB" : (mod == 1 ? "#7C3AED" : "#059669")));
                c.drawRect(40f, 160f, Math.max(120, w - 40), Math.max(240, h / 2), accent);

                Paint band2 = new Paint();
                band2.setColor(Color.parseColor("#0EA5E9"));
                c.drawRect(40f, Math.max(248, (h / 2) + 12f), Math.max(120, w - 40), Math.max(280, (h / 2) + 48f), band2);

                Paint band3 = new Paint();
                band3.setColor(Color.parseColor("#F59E0B"));
                c.drawRect(40f, Math.max(288, (h / 2) + 56f), Math.max(120, w - 40), Math.max(320, (h / 2) + 92f), band3);

                Paint whitePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
                whitePaint.setColor(Color.WHITE);
                whitePaint.setTextSize(20f);
                c.drawText("ONEVIEW PDF Runtime Verified — #" + (idx + 1), 64f, 224f, whitePaint);

                doc.finishPage(page);
            }
            try (FileOutputStream fos = new FileOutputStream(file)) {
                doc.writeTo(fos);
            }
        } finally {
            doc.close();
        }
    }

    private static void writeBytes(File file, byte[] bytes) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(file)) {
            fos.write(bytes);
        }
    }

    private static byte[] readAllBytes(File file) throws IOException {
        byte[] buf = new byte[(int) file.length()];
        try (FileInputStream fis = new FileInputStream(file)) {
            int offset = 0;
            while (offset < buf.length) {
                int n = fis.read(buf, offset, buf.length - offset);
                if (n <= 0) break;
                offset += n;
            }
            return offset == buf.length ? buf : Arrays.copyOf(buf, offset);
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public String getType(Uri uri) {
        String overrideMime = uri.getQueryParameter("mime");
        if (overrideMime != null && !overrideMime.trim().isEmpty()) {
            return overrideMime;
        }
        String name = uri.getLastPathSegment();
        if (name == null) return "application/octet-stream";
        int dot = name.lastIndexOf('.');
        String ext = (dot >= 0 && dot + 1 < name.length()) ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        switch (ext) {
            case "pdf": return "application/pdf";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "odt": return "application/vnd.oasis.opendocument.text";
            case "ods": return "application/vnd.oasis.opendocument.spreadsheet";
            case "odp": return "application/vnd.oasis.opendocument.presentation";
            case "epub": return "application/epub+zip";
            case "csv": return "text/csv";
            case "tsv": return "text/tab-separated-values";
            case "json": return "application/json";
            case "html": return "text/html";
            case "svg": return "image/svg+xml";
            case "rtf": return "application/rtf";
            case "png": return "image/png";
            case "zip": return "application/zip";
            case "doc": return "application/msword";
            default: return "application/octet-stream";
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        String name = uri.getLastPathSegment();
        if (name == null) name = "unknown";
        if ("inaccessible.pdf".equals(name)) {
            throw new SecurityException("Simulated revoked URI permission");
        }
        File file = null;
        try {
            file = ensureGeneratedFile(name);
        } catch (Throwable ignored) {
        }
        String displayName = uri.getQueryParameter("displayName");
        if (displayName == null) displayName = name;

        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            String col = cols[i];
            if (OpenableColumns.DISPLAY_NAME.equals(col)) {
                row[i] = displayName;
            } else if (OpenableColumns.SIZE.equals(col)) {
                row[i] = "nonseekable_pipe.pdf".equals(name) ? null : (file != null ? file.length() : 0L);
            } else {
                row[i] = null;
            }
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null) throw new FileNotFoundException("Missing segment");
        if ("inaccessible.pdf".equals(name)) {
            throw new SecurityException("Simulated revoked URI permission");
        }
        final File file;
        try {
            file = ensureGeneratedFile(name);
        } catch (Throwable e) {
            throw new FileNotFoundException("Cannot load fixture " + name + ": " + e.getMessage());
        }

        if ("nonseekable_pipe.pdf".equals(name)) {
            try {
                ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createPipe();
                ParcelFileDescriptor readEnd = pipe[0];
                final ParcelFileDescriptor writeEnd = pipe[1];
                Thread writer = new Thread(() -> {
                    try (FileInputStream in = new FileInputStream(file);
                         ParcelFileDescriptor.AutoCloseOutputStream out =
                                 new ParcelFileDescriptor.AutoCloseOutputStream(writeEnd)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                        }
                        out.flush();
                    } catch (Throwable ignored) {
                        try { writeEnd.close(); } catch (Throwable ignored2) {}
                    }
                }, "test-pdf-pipe");
                writer.setDaemon(true);
                writer.start();
                return readEnd;
            } catch (IOException e) {
                throw new FileNotFoundException("Pipe creation failed: " + e.getMessage());
            }
        }

        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) { return null; }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { return 0; }
}
