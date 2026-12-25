package com.hermes.lensa;

import androidx.activity.ComponentActivity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import com.homesoft.photo.libraw.LibRaw;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends ComponentActivity {
    private static final String PREFS = "lensa_settings";
    private static final String KEY_DARK = "dark";
    private static final String KEY_URI = "last_uri";
    private static final String KEY_PRESET = "last_preset";
    private static final int MAX_PREVIEW_EDGE = 480;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService previewWorker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private boolean dark;
    private Uri currentUri;
    private Bitmap previewOriginal;
    private Bitmap previewCorrected;
    private int fov = 220;
    private int strength = 100;
    private int projection = LensProcessor.RECTILINEAR;
    private boolean autoCrop = true;
    private int presetIndex = 7; // Custom preset
    private boolean loading;
    private boolean pendingPreview;
    private boolean saving;
    private boolean previewBusy;
    private boolean previewQueued;
    private int generation;
    private int previewGeneration;

    private LinearLayout root;
    private PreviewView preview;
    private LinearLayout emptyState;
    private View loadingOverlay;
    private ImageButton compareButton;
    private ImageButton themeButton;
    private ImageButton menuButton;
    private ImageButton cropButton;
    private TextView fovValue;
    private TextView strengthValue;
    private SeekBar fovSeek;
    private SeekBar strengthSeek;
    private TextView[] modeTabs;
    private View importButton;
    private View saveButton;

    private ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) loadPhoto(uri);
                }
            });

    @Override protected void onCreate(Bundle savedInstanceState) {
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        dark = prefs.getBoolean(KEY_DARK, true);
        presetIndex = prefs.getInt(KEY_PRESET, 7); // Load saved preset (default: Custom)
        applySystemBars();
        super.onCreate(savedInstanceState);
        buildUi();
        applyPreset(); // Apply saved preset settings
        if (!handleIntent(getIntent())) {
            String saved = prefs.getString(KEY_URI, null);
            if (saved != null) loadPhoto(Uri.parse(saved));
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private boolean handleIntent(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return false;
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri != null) loadPhoto(uri);
        return uri != null;
    }

    private void applySystemBars() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
    }

    private int bg() { return dark ? Color.parseColor("#0B0B0F") : Color.parseColor("#F7F7FB"); }
    private int surface() { return dark ? Color.parseColor("#14141A") : Color.WHITE; }
    private int surfaceAlt() { return dark ? Color.parseColor("#20202A") : Color.parseColor("#EEEAF8"); }
    private int text() { return dark ? Color.parseColor("#F5F3FF") : Color.parseColor("#17151F"); }
    private int muted() { return dark ? Color.parseColor("#A19CB5") : Color.parseColor("#6E687E"); }
    private int accent() { return dark ? Color.parseColor("#A78BFA") : Color.parseColor("#7C3AED"); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    private ImageButton iconButton(int icon, String description, OnClick action) {
        ImageButton button = new ImageButton(this);
        button.setImageResource(icon);
        button.setBackground(round(surfaceAlt(), 18));
        button.setColorFilter(muted());
        button.setContentDescription(description);
        button.setPadding(dp(11), dp(11), dp(11), dp(11));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(44), dp(44));
        params.setMarginEnd(dp(8));
        button.setLayoutParams(params);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private interface OnClick { void run(); }
    private interface OnValue { void run(int value); }

    private void buildUi() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg());
        root.setFitsSystemWindows(true);
        setContentView(root);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(20), dp(10), dp(16), dp(10));
        TextView title = label("Lensa", 24, text(), true);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        compareButton = iconButton(R.drawable.ic_compare, getString(R.string.toggle_compare), () -> {
            preview.setCompare(!preview.isCompare());
            compareButton.setColorFilter(preview.isCompare() ? accent() : muted());
            compareButton.setBackground(round(preview.isCompare() ? accentAlt() : surfaceAlt(), 18));
        });
        compareButton.setEnabled(false);
        toolbar.addView(compareButton);

        themeButton = iconButton(dark ? R.drawable.ic_light : R.drawable.ic_dark,
                getString(R.string.toggle_theme), this::toggleTheme);
        toolbar.addView(themeButton);

        menuButton = iconButton(R.drawable.ic_more, "Menu", this::showMenu);
        menuButton.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        toolbar.addView(menuButton);
        root.addView(toolbar);

        android.widget.FrameLayout previewWrap = new android.widget.FrameLayout(this);
        previewWrap.setPadding(dp(16), dp(8), dp(16), dp(16));
        preview = new PreviewView(this);
        previewWrap.addView(preview, new android.widget.FrameLayout.LayoutParams(-1, -1));
        preview.setBackground(round(surface(), 28));

        emptyState = new LinearLayout(this);
        emptyState.setOrientation(LinearLayout.VERTICAL);
        emptyState.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_aperture);
        mark.setColorFilter(accent());
        emptyState.addView(mark, new LinearLayout.LayoutParams(dp(56), dp(56)));
        TextView noPhoto = label(getString(R.string.no_photo), 18, text(), true);
        noPhoto.setGravity(Gravity.CENTER);
        noPhoto.setPadding(0, dp(16), 0, dp(8));
        emptyState.addView(noPhoto);
        TextView hint = label(getString(R.string.import_hint), 12, muted(), false);
        hint.setGravity(Gravity.CENTER);
        emptyState.addView(hint);
        previewWrap.addView(emptyState, new android.widget.FrameLayout.LayoutParams(-1, -1));

        loadingOverlay = new ProgressBar(this);
        loadingOverlay.setVisibility(View.GONE);
        android.widget.FrameLayout.LayoutParams loadingParams = new android.widget.FrameLayout.LayoutParams(dp(44), dp(44));
        loadingParams.gravity = Gravity.CENTER;
        previewWrap.addView(loadingOverlay, loadingParams);
        root.addView(previewWrap, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(round(surface(), 26));
        panel.setPadding(dp(18), dp(16), dp(18), dp(16));

        LinearLayout panelHead = new LinearLayout(this);
        panelHead.setGravity(Gravity.CENTER_VERTICAL);
        ImageView aperture = new ImageView(this);
        aperture.setImageResource(R.drawable.ic_aperture);
        aperture.setColorFilter(accent());
        panelHead.addView(aperture, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView panelTitle = label("Koreksi lensa", 16, text(), true);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
        titleParams.setMarginStart(dp(10));
        panelHead.addView(panelTitle, titleParams);
        ImageButton reset = iconButton(R.drawable.ic_reset, getString(R.string.reset), () -> {
            fov = 220; strength = 100; projection = LensProcessor.RECTILINEAR; autoCrop = true;
            syncControls(); schedulePreview();
        });
        reset.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        reset.setBackground(null);
        panelHead.addView(reset);
        panel.addView(panelHead);

        LinearLayout fovRow = valueRow(getString(R.string.fov), fovValue = new TextView(this));
        panel.addView(fovRow);
        fovSeek = seek(170, 240, fov - 170, value -> { fov = value + 170; fovValue.setText(fov + "°"); schedulePreview(); });
        panel.addView(fovSeek);

        LinearLayout strengthRow = valueRow(getString(R.string.strength), strengthValue = new TextView(this));
        LinearLayout.LayoutParams strengthParams = new LinearLayout.LayoutParams(-1, -2);
        strengthParams.topMargin = dp(4);
        panel.addView(strengthRow, strengthParams);
        strengthSeek = seek(0, 100, strength, value -> {
            strength = value;
            strengthValue.setText(value + "%");
            schedulePreview();
        });
        panel.addView(strengthSeek);

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {getString(R.string.rectilinear), getString(R.string.perspective), getString(R.string.equidistant)};
        modeTabs = new TextView[3];
        for (int i = 0; i < 3; i++) {
            TextView tab = label(names[i], 12, text(), true);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(4), dp(11), dp(4), dp(11));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
            if (i > 0) params.setMarginStart(dp(6));
            modes.addView(tab, params);
            final int mode = i;
            tab.setOnClickListener(v -> { projection = mode; syncModes(); schedulePreview(); });
            modeTabs[i] = tab;
        }
        LinearLayout.LayoutParams modesParams = new LinearLayout.LayoutParams(-1, -2);
        modesParams.topMargin = dp(8);
        panel.addView(modes, modesParams);

        // Preset filter row
        LinearLayout presetRow = new LinearLayout(this);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams presetRowParams = new LinearLayout.LayoutParams(-1, -2);
        presetRowParams.topMargin = dp(12);
        
        TextView presetLabel = label("Filter", 13, muted(), false);
        presetRow.addView(presetLabel, new LinearLayout.LayoutParams(0, -2, 0.3f));

        // Horizontal scroll for presets
        android.widget.HorizontalScrollView presetScroll = new android.widget.HorizontalScrollView(this);
        presetScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout presetButtons = new LinearLayout(this);
        presetButtons.setOrientation(LinearLayout.HORIZONTAL);
        
        for (int i = 0; i < LensPreset.PRESETS.length; i++) {
            final int idx = i;
            LensPreset preset = LensPreset.PRESETS[i];
            TextView presetBtn = label(preset.name, 11, muted(), false);
            presetBtn.setGravity(Gravity.CENTER);
            presetBtn.setPadding(dp(10), dp(8), dp(10), dp(8));
            presetBtn.setBackground(round(surfaceAlt(), 12));
            LinearLayout.LayoutParams pbParams = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) pbParams.setMarginStart(dp(6));
            presetButtons.addView(presetBtn, pbParams);
            presetBtn.setOnClickListener(v -> {
                presetIndex = idx;
                applyPreset();
                syncControls();
                schedulePreview();
            });
        }
        presetScroll.addView(presetButtons);
        presetRow.addView(presetScroll, new LinearLayout.LayoutParams(0, -2, 1));
        panel.addView(presetRow, presetRowParams);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(-1, -2);
        actionsParams.topMargin = dp(16);
        panel.addView(actions, actionsParams);

        cropButton = iconButton(R.drawable.ic_crop, getString(R.string.toggle_crop), () -> {
            autoCrop = !autoCrop;
            syncCrop();
            schedulePreview();
        });
        actions.addView(cropButton);
        TextView cropText = label("Crop", 12, muted(), true);
        LinearLayout.LayoutParams cropTextParams = new LinearLayout.LayoutParams(0, -2, 1);
        cropTextParams.setMarginStart(dp(2));
        actions.addView(cropText, cropTextParams);

        importButton = actionButton(R.drawable.ic_add, false, this::pickPhoto);
        LinearLayout.LayoutParams importParams = new LinearLayout.LayoutParams(dp(52), dp(52));
        importParams.setMarginEnd(dp(10));
        importButton.setLayoutParams(importParams);
        actions.addView(importButton);

        saveButton = actionButton(R.drawable.ic_save, true, () -> showMenu());
        saveButton.setAlpha(0.45f);
        actions.addView(saveButton, new LinearLayout.LayoutParams(dp(52), dp(52)));

        root.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        syncControls();
    }

    private LinearLayout valueRow(String name, TextView value) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(name, 13, muted(), false);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        value.setTextColor(text());
        value.setTextSize(14);
        value.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(value);
        return row;
    }

    private SeekBar seek(int min, int max, int progress, OnValue value) {
        SeekBar seek = new SeekBar(this);
        seek.setMin(min);
        seek.setMax(max);
        seek.setProgress(progress);
        android.content.res.ColorStateList tint = new android.content.res.ColorStateList(
                new int[][]{new int[0]}, new int[]{accent()});
        seek.setProgressTintList(tint);
        seek.setThumbTintList(tint);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int next, boolean fromUser) {
                if (fromUser) value.run(next);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        return seek;
    }

    private View actionButton(int icon, boolean primary, OnClick action) {
        TextView button = new TextView(this);
        button.setText("✓");
        button.setTextSize(22);
        button.setGravity(Gravity.CENTER);
        button.setTextColor(primary ? (dark ? Color.parseColor("#1B1230") : Color.WHITE) : accent());
        button.setBackground(round(primary ? accent() : surfaceAlt(), 18));
        button.setContentDescription(primary ? getString(R.string.save_photo) : getString(R.string.import_photo));
        // Text glyph supplies no icon; use compound drawable for reliable vector rendering.
        button.setText("");
        android.graphics.drawable.Drawable drawable = getDrawable(icon).mutate();
        drawable.setTint(button.getCurrentTextColor());
        button.setCompoundDrawablesWithIntrinsicBounds(drawable, null, null, null);
        button.setCompoundDrawablePadding(0);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private int accentAlt() { return dark ? Color.parseColor("#33284D") : Color.parseColor("#EDE5FF"); }

    private void syncControls() {
        fovSeek.setProgress(fov - 170);
        fovValue.setText(fov + "°");
        strengthSeek.setProgress(strength);
        strengthValue.setText(strength + "%");
        syncModes();
        syncCrop();
    }

    private void applyPreset() {
        LensPreset preset = LensPreset.getPreset(presetIndex);
        fov = preset.defaultFov;
        strength = (int) (preset.blendStrength * 100);
        projection = preset.defaultProjection;
        autoCrop = preset.autoFlatten;
        prefs.edit().putInt(KEY_PRESET, presetIndex).apply();
    }

    private void syncModes() {
        for (int i = 0; i < modeTabs.length; i++) {
            boolean selected = projection == i;
            modeTabs[i].setBackground(round(selected ? accentAlt() : bg(), 14));
            modeTabs[i].setTextColor(selected ? accent() : muted());
        }
    }

    private void syncCrop() {
        cropButton.setColorFilter(autoCrop ? accent() : muted());
        cropButton.setBackground(round(autoCrop ? accentAlt() : surfaceAlt(), 18));
        cropButton.setSelected(autoCrop);
    }

    private void toggleTheme() {
        dark = !dark;
        prefs.edit().putBoolean(KEY_DARK, dark).apply();
        recreate();
    }

    private void showMenu() {
        PopupMenu menu = new PopupMenu(this, menuButton);
        menu.getMenu().add(0, 1, 0, "Simpan JPEG");
        menu.getMenu().add(0, 2, 1, "Simpan PNG");
        menu.getMenu().add(0, 3, 2, "Simpan WEBP");
        menu.getMenu().add(0, 4, 3, "Bandingkan");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 4) {
                compareButton.performClick();
                return true;
            }
            if (previewOriginal == null) {
                Toast.makeText(this, R.string.no_photo, Toast.LENGTH_SHORT).show();
                return true;
            }
            savePhoto(item.getItemId());
            return true;
        });
        menu.show();
    }

    private void pickPhoto() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "image/*", "application/octet-stream", "application/x-adobe-dng", "image/x-adobe-dng"
        });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        picker.launch(intent);
    }

    private void loadPhoto(Uri uri) {
        generation++;
        pendingPreview = false;
        loading = true;
        currentUri = uri;
        emptyState.setVisibility(View.GONE);
        loadingOverlay.setVisibility(View.VISIBLE);
        saveButton.setAlpha(0.45f);
        compareButton.setEnabled(false);
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            prefs.edit().putString(KEY_URI, uri.toString()).apply();
        } catch (SecurityException ignored) { }
        final int ticket = generation;
        worker.execute(() -> {
            try {
                Bitmap previewBitmap = decode(uri, MAX_PREVIEW_EDGE);
                LensProcessor.Result corrected = LensProcessor.correct(pixels(previewBitmap), previewBitmap.getWidth(),
                        previewBitmap.getHeight(), fov, strength / 100.0, projection, autoCrop);
                Bitmap correctedBitmap = Bitmap.createBitmap(corrected.pixels, corrected.width,
                        corrected.height, Bitmap.Config.ARGB_8888);
                main.post(() -> {
                    if (ticket != generation || isFinishing()) return;
                    previewOriginal = previewBitmap;
                    previewCorrected = correctedBitmap;
                    preview.setImages(previewOriginal, previewCorrected);
                    preview.setCompare(false);
                    compareButton.setColorFilter(muted());
                    compareButton.setBackground(round(surfaceAlt(), 18));
                    loading = false;
                    loadingOverlay.setVisibility(View.GONE);
                    compareButton.setEnabled(true);
                    saveButton.setAlpha(1f);
                    if (pendingPreview) {
                        pendingPreview = false;
                        schedulePreview();
                    }
                });
            } catch (Exception error) {
                Log.e("Lensa", "Failed to load " + uri, error);
                main.post(() -> {
                    if (ticket != generation || isFinishing()) return;
                    loading = false;
                    loadingOverlay.setVisibility(View.GONE);
                    emptyState.setVisibility(View.VISIBLE);
                    Toast.makeText(this, R.string.decode_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private Bitmap decode(Uri uri, int maxEdge) throws Exception {
        String type = getContentResolver().getType(uri);
        String name = queryName(uri);
        if (isRaw(type, name)) return decodeRaw(uri, maxEdge);
        try {
            return decodeStandard(uri, maxEdge);
        } catch (Exception standardError) {
            Log.w("Lensa", "System decoder failed, trying LibRaw", standardError);
            return decodeRaw(uri, maxEdge);
        }
    }

    private Bitmap decodeStandard(Uri uri, int maxEdge) throws Exception {
        android.graphics.ImageDecoder.Source source = android.graphics.ImageDecoder.createSource(getContentResolver(), uri);
        return android.graphics.ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
            decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB));
            int width = info.getSize().getWidth();
            int height = info.getSize().getHeight();
            int largest = Math.max(width, height);
            if (largest > maxEdge) {
                double ratio = maxEdge / (double) largest;
                decoder.setTargetSize(Math.max(1, (int) (width * ratio)), Math.max(1, (int) (height * ratio)));
            }
        });
    }

    private Bitmap decodeRaw(Uri uri, int maxEdge) throws Exception {
        File raw = File.createTempFile("lensa-raw-", ".raw", getCacheDir());
        try {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new IOException("Cannot open image");
                try (OutputStream out = new FileOutputStream(raw)) {
                    byte[] buffer = new byte[32768];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
            }
            try (LibRaw libRaw = new LibRaw()) {
                int opened = libRaw.open(raw.getAbsolutePath());
                if (opened != 0) throw new android.system.ErrnoException("LibRaw open", opened);
                libRaw.setQuality(3);
                libRaw.setHalfSize(maxEdge <= 2048);
                libRaw.setOutputColorSpace(LibRaw.COLORSPACE_SRGB);
                libRaw.setUseCameraMatrix(LibRaw.USE_CAMERA_MATRIX_ALWAYS);
                int processed = libRaw.dcrawProcess();
                if (processed != 0) throw new android.system.ErrnoException("LibRaw process", processed);
                Bitmap decoded = libRaw.getMutableBitmap(Bitmap.Config.ARGB_8888);
                if (decoded == null) throw new IOException("LibRaw returned no image");
                return scaleForPreview(decoded, maxEdge);
            }
        } finally {
            raw.delete();
        }
    }

    private String queryName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) { }
        return "";
    }

    private static boolean isRaw(String type, String name) {
        String mime = type == null ? "" : type.toLowerCase(Locale.ROOT);
        String lower = name.toLowerCase(Locale.ROOT);
        return mime.contains("raw") || mime.contains("dng")
                || lower.matches(".*\\.(dng|nef|nrw|cr2|cr3|arw|orf|rw2|raf|pef|raw|srw|3fr|erf|kdc|mef|mos|mrw|obm|qtk|iiq)$");
    }

    private Bitmap scaleForPreview(Bitmap source) { return scaleForPreview(source, MAX_PREVIEW_EDGE); }

    private Bitmap scaleForPreview(Bitmap source, int maxEdge) {
        int largest = Math.max(source.getWidth(), source.getHeight());
        if (largest <= maxEdge) return source;
        float scale = maxEdge / (float) largest;
        return Bitmap.createScaledBitmap(source, Math.max(1, Math.round(source.getWidth() * scale)),
                Math.max(1, Math.round(source.getHeight() * scale)), true);
    }

    private int[] pixels(Bitmap bitmap) {
        int[] pixels = new int[bitmap.getWidth() * bitmap.getHeight()];
        bitmap.getPixels(pixels, 0, bitmap.getWidth(), 0, 0, bitmap.getWidth(), bitmap.getHeight());
        return pixels;
    }

    private void schedulePreview() {
        if (previewOriginal == null) return;
        if (loading) {
            pendingPreview = true;
            return;
        }
        final int ticket = ++previewGeneration;
        // Always start new preview, cancel old one implicitly via ticket check
        startPreview(ticket);
    }

    private void startPreview(int ticket) {
        previewBusy = true;
        previewQueued = false;
        Bitmap source = previewOriginal;
        final double currentFov = fov;
        final double currentStrength = strength / 100.0;
        final int currentProjection = projection;
        final boolean currentCrop = autoCrop;
        previewWorker.execute(() -> {
            try {
                // Check if this ticket is still valid (not cancelled by newer request)
                if (ticket != previewGeneration) return;
                LensProcessor.Result result = LensProcessor.correct(pixels(source), source.getWidth(),
                        source.getHeight(), currentFov, currentStrength, currentProjection, currentCrop);
                Bitmap bitmap = Bitmap.createBitmap(result.pixels, result.width, result.height, Bitmap.Config.ARGB_8888);
                main.post(() -> {
                    if (ticket == previewGeneration) {
                        previewCorrected = bitmap;
                        preview.setImages(previewOriginal, bitmap);
                    }
                    finishPreview();
                });
            } catch (Exception error) {
                Log.e("Lensa", "Preview failed", error);
                main.post(this::finishPreview);
            }
        });
    }

    private void finishPreview() {
        previewBusy = false;
    }

    private void savePhoto(int format) {
        if (saving || loading || previewOriginal == null) return;
        saving = true;
        loading = true;
        loadingOverlay.setVisibility(View.VISIBLE);
        final int ticket = ++generation;
        final Uri sourceUri = currentUri;
        final double currentFov = fov;
        final int currentStrength = strength;
        final int currentProjection = projection;
        final boolean currentCrop = autoCrop;
        worker.execute(() -> {
            Uri saved = null;
            try {
                Bitmap source = decode(sourceUri, Integer.MAX_VALUE);
                LensProcessor.Result result = LensProcessor.correct(pixels(source), source.getWidth(),
                        source.getHeight(), currentFov, currentStrength / 100.0, currentProjection, currentCrop);
                Bitmap output = Bitmap.createBitmap(result.pixels, result.width, result.height, Bitmap.Config.ARGB_8888);
                String extension = format == 2 ? "png" : format == 3 ? "webp" : "jpg";
                String mime = format == 2 ? "image/png" : format == 3 ? "image/webp" : "image/jpeg";
                String name = "Lensa_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + "." + extension;
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, mime);
                if (Build.VERSION.SDK_INT >= 29) {
                    values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Lensa");
                    values.put(MediaStore.Images.Media.IS_PENDING, 1);
                }
                Uri collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                saved = getContentResolver().insert(collection, values);
                if (saved == null) throw new IllegalStateException("MediaStore insert failed");
                try (OutputStream stream = getContentResolver().openOutputStream(saved)) {
                    if (stream == null) throw new IllegalStateException("OutputStream missing");
                    if (!output.compress(format == 2 ? Bitmap.CompressFormat.PNG
                            : format == 3 ? Bitmap.CompressFormat.WEBP : Bitmap.CompressFormat.JPEG,
                            95, stream)) throw new IllegalStateException("Compression failed");
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    values.clear();
                    values.put(MediaStore.Images.Media.IS_PENDING, 0);
                    getContentResolver().update(saved, values, null, null);
                }
                final Uri handle = saved;
                main.post(() -> {
                    if (ticket == generation && !isFinishing()) {
                        finishSaving();
                        Toast.makeText(this, getString(R.string.saved) + "\n" + handle, Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception error) {
                if (saved != null) getContentResolver().delete(saved, null, null);
                main.post(() -> {
                    if (ticket == generation && !isFinishing()) {
                        finishSaving();
                        Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void finishSaving() {
        saving = false;
        loading = false;
        loadingOverlay.setVisibility(View.GONE);
        if (pendingPreview) {
            pendingPreview = false;
            schedulePreview();
        }
    }

    @Override protected void onDestroy() {
        generation++;
        previewGeneration++;
        worker.shutdownNow();
        previewWorker.shutdownNow();
        super.onDestroy();
    }
}
