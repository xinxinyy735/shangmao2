package cn.tgu.shangmao2;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Camera;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.HybridBinarizer;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 扫码页：Camera 预览 + ZXing 解码（NV21）。
 * 识别到二维码后把文本回给调用方，胖乖洗衣拿它当机器码 / NQT。
 */
public class QrScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {

    public static final String EXTRA_RESULT = "qrcode_text";
    private static final int REQ_CAM = 3101;

    private SurfaceView view;
    private SurfaceHolder holder;
    private Camera camera;
    private MultiFormatReader reader;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean decoding;
    private TextView hint;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new SurfaceView(this);
        root.addView(view, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        hint = new TextView(this);
        hint.setText("把二维码放进取景框\n正在启动相机…");
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(15);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 120;
        lp.gravity = Gravity.BOTTOM;
        root.addView(hint, lp);

        setContentView(root);
        holder = view.getHolder();
        holder.addCallback(this);

        reader = new MultiFormatReader();
        Map<DecodeHintType, Object> hints = new EnumMap<DecodeHintType, Object>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.POSSIBLE_FORMATS,
                java.util.Arrays.asList(com.google.zxing.BarcodeFormat.QR_CODE));
        reader.setHints(hints);

        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_CAM) {
            if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
                openCamera();
            } else {
                hint.setText("没有相机权限，去系统设置里允许相机后再试");
            }
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder h) {
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCamera();
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder h, int f, int w, int ht) {
        if (camera != null) {
            try { camera.setDisplayOrientation(90); } catch (Throwable ignored) { }
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder h) {
        closeCamera();
    }

    private void openCamera() {
        if (camera != null) return;
        try {
            camera = Camera.open();
            Camera.Parameters p = camera.getParameters();
            List<Camera.Size> sizes = p.getSupportedPreviewSizes();
            Camera.Size pick = null;
            for (Camera.Size s : sizes) {
                if (pick == null || Math.abs(s.width - 1280) < Math.abs(pick.width - 1280)) pick = s;
            }
            if (pick != null) p.setPreviewSize(pick.width, pick.height);
            List<String> modes = p.getSupportedFocusModes();
            if (modes != null && modes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            try { p.setPreviewFormat(android.graphics.ImageFormat.NV21); } catch (Throwable ignored) { }
            camera.setParameters(p);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(holder);
            Camera.Size sz = p.getPreviewSize();
            camera.addCallbackBuffer(new byte[sz.width * sz.height * 3 / 2]);
            camera.setPreviewCallbackWithBuffer(this);
            camera.startPreview();
            hint.setText("把二维码放进取景框");
        } catch (Throwable t) {
            camera = null;
            hint.setText("相机打不开：" + t.getMessage());
        }
    }

    private void closeCamera() {
        if (camera == null) return;
        try { camera.setPreviewCallbackWithBuffer(null); camera.stopPreview(); camera.release(); }
        catch (Throwable ignored) { }
        camera = null;
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera cam) {
        if (data == null) return;
        if (!decoding) {
            decoding = true;
            final byte[] frame = data;
            final Camera.Size sz = cam.getParameters().getPreviewSize();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    String text = decode(frame, sz.width, sz.height);
                    decoding = false;
                    if (text != null && !text.isEmpty()) {
                        ui.post(new Runnable() {
                            @Override public void run() { finishWith(text); }
                        });
                    }
                }
            }).start();
        }
        try { cam.addCallbackBuffer(data); } catch (Throwable ignored) { }
    }

    private String decode(byte[] data, int w, int h) {
        try {
            PlanarYUVLuminanceSource src = new PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false);
            BinaryBitmap bmp = new BinaryBitmap(new HybridBinarizer(src));
            com.google.zxing.Result r = reader.decodeWithState(bmp);
            return r == null ? null : r.getText();
        } catch (Throwable t) {
            return null;
        } finally {
            reader.reset();
        }
    }

    private void finishWith(String text) {
        try {
            Intent i = new Intent();
            i.putExtra(EXTRA_RESULT, text);
            setResult(RESULT_OK, i);
        } catch (Throwable ignored) { }
        finish();
    }

    @Override
    protected void onDestroy() {
        closeCamera();
        super.onDestroy();
    }
}
