package com.xiao.guard;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Display;
import android.view.WindowManager;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 直接使用 Camera2 API 打开前置摄像头拍照，返回 JPEG 字节 */
public class FrontCamera {
    public static String lastError = "";

    public static byte[] captureJpeg(Context ctx) {
        lastError = "";
        if (ctx.checkSelfPermission("android.permission.CAMERA") != 0) {
            Root.exec("pm grant com.xiao.guard android.permission.CAMERA");
        }
        CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        if (cm == null) {
            lastError = "无法获取 CameraManager";
            return null;
        }
        String frontId = null;
        int sensorOrientation = 0;
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT) {
                    frontId = id;
                    Integer so = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
                    if (so != null) sensorOrientation = so;
                    break;
                }
            }
        } catch (Exception e) {
            lastError = "枚举摄像头失败: " + e.getMessage();
            return null;
        }
        if (frontId == null) {
            lastError = "未找到前置摄像头";
            return null;
        }

        final int sensorOri = sensorOrientation;
        HandlerThread thread = new HandlerThread("xg-camera");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        final CountDownLatch opened = new CountDownLatch(1);
        final CountDownLatch configured = new CountDownLatch(1);
        final CountDownLatch captured = new CountDownLatch(1);
        final AtomicReference<CameraDevice> deviceRef = new AtomicReference<CameraDevice>();
        final AtomicReference<ImageReader> readerRef = new AtomicReference<ImageReader>();
        final AtomicReference<byte[]> jpegRef = new AtomicReference<byte[]>();
        final AtomicReference<String> errRef = new AtomicReference<String>("");
        byte[] result = null;

        try {
            final Size[] sizes = cm.getCameraCharacteristics(frontId)
                    .get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                    .getOutputSizes(ImageFormat.JPEG);
            Size size = pickSize(sizes);
            ImageReader reader = ImageReader.newInstance(size.getWidth(), size.getHeight(), ImageFormat.JPEG, 2);
            readerRef.set(reader);
            reader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
                @Override
                public void onImageAvailable(ImageReader r) {
                    Image img = null;
                    try {
                        img = r.acquireLatestImage();
                        if (img == null) return;
                        ByteBuffer bb = img.getPlanes()[0].getBuffer();
                        byte[] bytes = new byte[bb.remaining()];
                        bb.get(bytes);
                        jpegRef.set(bytes);
                    } catch (Exception e) {
                        errRef.set("读取图像失败: " + e.getMessage());
                    } finally {
                        if (img != null) img.close();
                        captured.countDown();
                    }
                }
            }, handler);

            cm.openCamera(frontId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(CameraDevice camera) {
                    deviceRef.set(camera);
                    opened.countDown();
                }

                @Override
                public void onDisconnected(CameraDevice camera) {
                    errRef.set("摄像头断开");
                    opened.countDown();
                    configured.countDown();
                    captured.countDown();
                }

                @Override
                public void onError(CameraDevice camera, int error) {
                    errRef.set("摄像头打开失败(code=" + error + ")");
                    opened.countDown();
                    configured.countDown();
                    captured.countDown();
                }
            }, handler);

            if (!opened.await(8, TimeUnit.SECONDS) || deviceRef.get() == null) {
                lastError = errRef.get().isEmpty() ? "打开前置摄像头超时" : errRef.get();
                return null;
            }
            final CameraDevice device = deviceRef.get();
            device.createCaptureSession(Arrays.asList(reader.getSurface()),
                    new android.hardware.camera2.CameraCaptureSession.StateCallback() {
                        @Override
                        public void onConfigured(android.hardware.camera2.CameraCaptureSession session) {
                            try {
                                CaptureRequest.Builder req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                                req.addTarget(reader.getSurface());
                                req.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                                int rot = 0;
                                try {
                                    Display d = ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
                                    rot = d.getRotation() * 90;
                                } catch (Exception ignored) {
                                }
                                req.set(CaptureRequest.JPEG_ORIENTATION, (sensorOri - rot + 360) % 360);
                                session.capture(req.build(), null, handler);
                            } catch (Exception e) {
                                errRef.set("拍照请求失败: " + e.getMessage());
                                captured.countDown();
                            }
                            configured.countDown();
                        }

                        @Override
                        public void onConfigureFailed(android.hardware.camera2.CameraCaptureSession session) {
                            errRef.set("相机会话配置失败");
                            configured.countDown();
                            captured.countDown();
                        }
                    }, handler);

            if (!configured.await(8, TimeUnit.SECONDS)) {
                lastError = errRef.get().isEmpty() ? "相机会话超时" : errRef.get();
                return null;
            }
            if (!captured.await(10, TimeUnit.SECONDS)) {
                lastError = errRef.get().isEmpty() ? "等待照片超时" : errRef.get();
                return null;
            }
            result = jpegRef.get();
            if (result == null || result.length < 1000) {
                lastError = errRef.get().isEmpty() ? "未获取到图像数据" : errRef.get();
                return null;
            }
        } catch (Exception e) {
            lastError = "拍照异常: " + e.getMessage();
        } finally {
            if (deviceRef.get() != null) try { deviceRef.get().close(); } catch (Exception ignored) {}
            if (readerRef.get() != null) try { readerRef.get().close(); } catch (Exception ignored) {}
            handler.post(new Runnable() {
                @Override
                public void run() {
                    thread.quitSafely();
                }
            });
        }
        return result;
    }

    private static Size pickSize(Size[] sizes) {
        if (sizes == null || sizes.length == 0) return new Size(1280, 720);
        Size best = sizes[0];
        for (Size s : sizes) {
            long a = (long) s.getWidth() * s.getHeight();
            long b = (long) best.getWidth() * best.getHeight();
            if (a > b && a <= 3840L * 2160L) best = s;
        }
        return best;
    }
}
