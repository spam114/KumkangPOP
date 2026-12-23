package com.symbol.kumkangpop.view;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import com.symbol.kumkangpop.R;
import com.symbol.kumkangpop.model.object.StockOut3Detail;
import com.symbol.kumkangpop.model.object.Users;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.text.DecimalFormat;

@SuppressLint("MissingPermission")
public class M110TestPrinter {
    public interface Callback {
        void onStatus(String message);
        void onDone(boolean success, String message);
    }

    private static final String TAG = "M110";
    private static final String PREFS = "m110_printer_prefs";
    private static final String KEY_MAC = "printer_mac";
    private static final int PRINTER_WIDTH_DOTS = 384;
    private static final int LABEL_HEIGHT_DOTS = 640;
    private static final int QR_SIZE_DOTS = 200;
    private static final int RASTER_CHUNK_SIZE = 128;
    private static final UUID CLIENT_CHARACTERISTIC_CONFIG_UUID =
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final long SCAN_TIMEOUT_MS = 10_000L;
    private static final long CONNECT_TIMEOUT_MS = 15_000L;

    private final Context context;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Deque<Transmission> chunks = new ArrayDeque<>();
    private Callback callback;
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeCharacteristic;
    private BluetoothGattCharacteristic notifyCharacteristic;
    private int mtu = 23;
    private boolean scanning;
    private boolean finished;
    private boolean busy;
    private boolean waitingForWriteCallback;
    private boolean waitingForNotificationSetup;
    private boolean transmissionStarted;
    private boolean connectionCheckOnly;
    private long nextWriteDelayMs;
    private int printSession;

    private static final class Transmission {
        private final byte[] data;
        private final long delayAfterMs;

        private Transmission(byte[] data, long delayAfterMs) {
            this.data = data;
            this.delayAfterMs = delayAfterMs;
        }
    }

    public M110TestPrinter(Context context) {
        this.context = context.getApplicationContext();
    }

    public void printQr(String text, Callback callback) {
        try {
            printLabel(renderLabel(text), callback);
        } catch (Exception e) {
            Log.e(TAG, "Failed to create QR label", e);
            callback.onDone(false, "QR 생성 실패: " + e.getMessage());
        }
    }

    public void printFieldPackingTag(StockOut3Detail tag, Callback callback) {
        try {
            printLabel(renderLabel(tag), callback);
        } catch (Exception e) {
            Log.e(TAG, "Failed to create field packing label", e);
            callback.onDone(false, text("스티커 생성 실패: ", "Label creation failed: ") + e.getMessage());
        }
    }

    public void ensureConnected(Callback callback) {
        if (busy) {
            callback.onStatus(text("프린터 작업이 진행 중입니다", "A printer task is already in progress."));
            return;
        }
        busy = true;
        finished = false;
        connectionCheckOnly = true;
        this.callback = callback;
        int session = ++printSession;

        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            finish(false, text("이 기기는 블루투스를 지원하지 않습니다", "This device does not support Bluetooth."));
            return;
        }
        if (!adapter.isEnabled()) {
            finish(false, text("블루투스를 켜 주세요", "Turn on Bluetooth."));
            return;
        }
        if (gatt != null && writeCharacteristic != null) {
            finish(true, text("프린터 연결 완료", "Printer connected."));
            return;
        }

        String mac = preferences().getString(KEY_MAC, null);
        if (mac != null && BluetoothAdapter.checkBluetoothAddress(mac)) {
            status(text("저장된 프린터에 연결 중...", "Connecting to the saved printer..."));
            connect(adapter.getRemoteDevice(mac), session);
        } else {
            startScan(session);
        }
    }

    private void printLabel(Bitmap label, Callback callback) {
        if (busy) {
            callback.onStatus(text("이미 출력 중입니다", "Printing is already in progress."));
            return;
        }
        busy = true;
        finished = false;
        connectionCheckOnly = false;
        this.callback = callback;
        int session = ++printSession;

        BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null) {
            finish(false, text("이 기기는 블루투스를 지원하지 않습니다", "This device does not support Bluetooth."));
            return;
        }
        if (!adapter.isEnabled()) {
            finish(false, text("블루투스를 켜 주세요", "Turn on Bluetooth."));
            return;
        }

        queuePrintJob(label);
        Log.d(TAG, "print commands=" + chunks.size());

        if (gatt != null && writeCharacteristic != null) {
            status(text("저장된 프린터로 출력 중...", "Printing with the saved printer..."));
            startTransmission();
            return;
        }

        String mac = preferences().getString(KEY_MAC, null);
        if (mac != null && BluetoothAdapter.checkBluetoothAddress(mac)) {
            status(text("저장된 프린터에 연결 중...", "Connecting to the saved printer..."));
            connect(adapter.getRemoteDevice(mac), session);
        } else {
            startScan(session);
        }
    }

    public void close() {
        if (!finished) {
            finish(false, text("출력이 취소되었습니다", "Printing was cancelled."));
        }
    }

    private void startScan(int session) {
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            finish(false, text("스캔을 시작할 수 없습니다", "Unable to start scanning."));
            return;
        }
        status(text("프린터 검색 중...", "Searching for a printer..."));
        scanning = true;
        scanner.startScan(null, new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scanCallback);
        mainHandler.postDelayed(() -> {
            if (session == printSession && scanning) {
                stopScan();
                finish(false, text("프린터를 찾지 못했습니다. 전원과 다른 폰 연결 여부를 확인하세요",
                        "Printer not found. Check its power and connection to another phone."));
            }
        }, SCAN_TIMEOUT_MS);
    }

    private void stopScan() {
        if (scanning && scanner != null) {
            scanner.stopScan(scanCallback);
        }
        scanning = false;
    }

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            String name = result.getScanRecord() == null ? null : result.getScanRecord().getDeviceName();
            if (name == null) {
                name = result.getDevice().getName();
            }
            Log.d(TAG, "scan: " + name + " " + result.getDevice().getAddress()
                    + " rssi=" + result.getRssi());
            if (!scanning || name == null) {
                return;
            }
            if (name.startsWith("Q") || name.toUpperCase(Locale.ROOT).contains("M110")) {
                stopScan();
                Log.d(TAG, "printer found: " + name);
                preferences().edit().putString(KEY_MAC, result.getDevice().getAddress()).apply();
                status(text("프린터 발견: ", "Printer found: ") + name);
                connect(result.getDevice(), printSession);
            }
        }

        @Override
        public void onScanFailed(int errorCode) {
            scanning = false;
            finish(false, text("스캔 실패 (code ", "Scan failed (code ") + errorCode + ")");
        }
    };

    private void connect(BluetoothDevice device, int session) {
        status(text("연결 중...", "Connecting..."));
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
        mainHandler.postDelayed(() -> {
            if (session == printSession && !finished && writeCharacteristic == null) {
                finish(false, text("연결 시간 초과", "Connection timed out."));
            }
        }, CONNECT_TIMEOUT_MS);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt bluetoothGatt, int status, int newState) {
            if (bluetoothGatt != gatt) {
                bluetoothGatt.close();
                return;
            }
            Log.d(TAG, "state status=" + status + " newState=" + newState);
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                status(text("연결됨", "Connected."));
                if (!bluetoothGatt.requestMtu(512)) {
                    Log.d(TAG, "MTU request was rejected; using default MTU");
                    bluetoothGatt.discoverServices();
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                bluetoothGatt.close();
                if (gatt == bluetoothGatt) {
                    gatt = null;
                }
                if (!finished) {
                    finish(false, text("연결이 끊겼습니다 (status ", "Connection lost (status ") + status + ")");
                }
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt bluetoothGatt, int newMtu, int status) {
            if (bluetoothGatt != gatt) {
                bluetoothGatt.close();
                return;
            }
            if (status == BluetoothGatt.GATT_SUCCESS) {
                mtu = newMtu;
            }
            Log.d(TAG, "mtu=" + mtu + " status=" + status);
            bluetoothGatt.discoverServices();
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt bluetoothGatt, int status) {
            if (bluetoothGatt != gatt) {
                bluetoothGatt.close();
                return;
            }
            if (status != BluetoothGatt.GATT_SUCCESS) {
                finish(false, text("서비스 검색 실패 (status ", "Service discovery failed (status ") + status + ")");
                return;
            }
            BluetoothGattCharacteristic preferred = null;
            BluetoothGattCharacteristic fallback = null;
            for (BluetoothGattService service : bluetoothGatt.getServices()) {
                Log.d(TAG, "service " + service.getUuid());
                for (BluetoothGattCharacteristic characteristic : service.getCharacteristics()) {
                    int properties = characteristic.getProperties();
                    Log.d(TAG, "  char " + characteristic.getUuid()
                            + " props=0x" + Integer.toHexString(properties));
                    if (characteristic.getUuid().toString().toLowerCase(Locale.ROOT).contains("ff03")) {
                        notifyCharacteristic = characteristic;
                    }
                    boolean writable = (properties & (BluetoothGattCharacteristic.PROPERTY_WRITE
                            | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0;
                    if (!writable) {
                        continue;
                    }
                    if (characteristic.getUuid().toString().toLowerCase(Locale.ROOT).contains("ff02")) {
                        preferred = characteristic;
                    } else if (fallback == null) {
                        fallback = characteristic;
                    }
                }
            }
            writeCharacteristic = preferred != null ? preferred : fallback;
            if (writeCharacteristic == null) {
                finish(false, text("쓰기 가능한 특성을 찾지 못했습니다",
                        "No writable printer characteristic was found."));
                return;
            }
            Log.d(TAG, "write char=" + writeCharacteristic.getUuid());
            enableNotificationsThenPrint(bluetoothGatt);
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt bluetoothGatt,
                                          BluetoothGattCharacteristic characteristic, int status) {
            if (bluetoothGatt != gatt) {
                bluetoothGatt.close();
                return;
            }
            if (!waitingForWriteCallback) {
                return;
            }
            waitingForWriteCallback = false;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                finish(false, text("전송 실패 (status ", "Transfer failed (status ") + status + ")");
                return;
            }
            mainHandler.postDelayed(M110TestPrinter.this::writeNext, nextWriteDelayMs);
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt bluetoothGatt,
                                      BluetoothGattDescriptor descriptor, int status) {
            if (bluetoothGatt != gatt || !waitingForNotificationSetup) {
                return;
            }
            waitingForNotificationSetup = false;
            Log.d(TAG, "notification setup status=" + status);
            completeConnectionCheckOrStartTransmission();
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt bluetoothGatt,
                                            BluetoothGattCharacteristic characteristic) {
            Log.d(TAG, "notify " + characteristic.getUuid() + " data="
                    + toHex(characteristic.getValue()));
        }
    };

    private void enableNotificationsThenPrint(BluetoothGatt bluetoothGatt) {
        if (notifyCharacteristic == null
                || (notifyCharacteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) == 0
                || !bluetoothGatt.setCharacteristicNotification(notifyCharacteristic, true)) {
            completeConnectionCheckOrStartTransmission();
            return;
        }

        BluetoothGattDescriptor descriptor =
                notifyCharacteristic.getDescriptor(CLIENT_CHARACTERISTIC_CONFIG_UUID);
        if (descriptor == null) {
            Log.d(TAG, "notification descriptor unavailable");
            completeConnectionCheckOrStartTransmission();
            return;
        }

        waitingForNotificationSetup = true;
        boolean accepted;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            accepted = bluetoothGatt.writeDescriptor(descriptor,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    == android.bluetooth.BluetoothStatusCodes.SUCCESS;
        } else {
            descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            accepted = bluetoothGatt.writeDescriptor(descriptor);
        }
        if (!accepted) {
            waitingForNotificationSetup = false;
            Log.d(TAG, "notification setup was rejected");
            completeConnectionCheckOrStartTransmission();
        }
    }

    private void completeConnectionCheckOrStartTransmission() {
        if (connectionCheckOnly) {
            finish(true, text("프린터 연결 완료", "Printer connected."));
        } else {
            startTransmission();
        }
    }

    private void startTransmission() {
        if (finished || transmissionStarted) {
            return;
        }
        transmissionStarted = true;
        status(text("전송 중... (", "Transferring... (") + chunks.size()
                + text("조각)", " chunks)"));
        writeNext();
    }

    private void writeNext() {
        if (finished || gatt == null) {
            return;
        }
        Transmission transmission = chunks.poll();
        if (transmission == null) {
            finish(true, text("출력 완료", "Printing complete."));
            return;
        }
        byte[] data = transmission.data;
        nextWriteDelayMs = transmission.delayAfterMs;
        boolean supportsWriteWithoutResponse = (writeCharacteristic.getProperties()
                & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
        int writeType = supportsWriteWithoutResponse
                ? BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                : BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        waitingForWriteCallback = writeType == BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT;
        boolean accepted;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            accepted = gatt.writeCharacteristic(writeCharacteristic, data, writeType)
                    == android.bluetooth.BluetoothStatusCodes.SUCCESS;
        } else {
            writeCharacteristic.setWriteType(writeType);
            writeCharacteristic.setValue(data);
            accepted = gatt.writeCharacteristic(writeCharacteristic);
        }
        if (!accepted) {
            waitingForWriteCallback = false;
            chunks.addFirst(transmission);
            mainHandler.postDelayed(this::writeNext, 30L);
        } else if (!waitingForWriteCallback) {
            mainHandler.postDelayed(this::writeNext, nextWriteDelayMs);
        }
    }

    static Bitmap renderQrLabel(String text, int width, int height) throws Exception {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 0);
        BitMatrix matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        int modules = matrix.getWidth();
        int scale = Math.max(1, (Math.min(QR_SIZE_DOTS, Math.min(width, height) - 32)) / modules);
        int size = modules * scale;
        int offsetX = (width - size) / 2;
        int offsetY = (height - size) / 2;

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint();
        paint.setColor(Color.BLACK);
        paint.setAntiAlias(false);
        for (int y = 0; y < modules; y++) {
            for (int x = 0; x < modules; x++) {
                if (matrix.get(x, y)) {
                    canvas.drawRect(offsetX + x * scale, offsetY + y * scale,
                            offsetX + (x + 1) * scale, offsetY + (y + 1) * scale, paint);
                }
            }
        }
        return bitmap;
    }

    private Bitmap renderLabel(String qrText) throws Exception {
        return renderLabel(qrText, "2026-11-09", "BINASTRA BUILDERS SDN BHD(VIVIDZ)",
                "AL-WALL", "600*2400", "수량 : 10 EA");
    }

    private Bitmap renderLabel(StockOut3Detail tag) throws Exception {
        DecimalFormat amountFormat = new DecimalFormat("###,###.####");
        boolean isStandard = tag.Type == 1;
        String amountText = (isStandard
                ? (Users.Language == 0 ? "수량 : " : "Qty : ")
                : (Users.Language == 0 ? "중량 : " : "Weight : "))
                + amountFormat.format(isStandard ? tag.Qty : tag.Weight)
                + (isStandard ? " EA" : " KG");
        String site = valueOrEmpty(tag.CustomerName) + "(" + valueOrEmpty(tag.LocationName) + ")";
        String tagTypeName = getTagTypeName(tag.Type);
        String partName = isStandard ? tag.PartName : tagTypeName;
        String partSpec = isStandard ? tag.PartSpec : tagTypeName;
        return renderLabel(tag.ItemTag, tag.IssueDate, site, partName, partSpec, amountText);
    }

    private Bitmap renderLabel(String qrText, String issueDate, String site, String partName,
                               String partSpec, String amountText) throws Exception {
        View labelView = LayoutInflater.from(context).inflate(R.layout.layout_m110_label, null, false);
        ((TextView) labelView.findViewById(R.id.tvLabelDate)).setText(
                (Users.Language == 0 ? "날짜 : " : "Date : ") + dateOnly(issueDate));
        ((TextView) labelView.findViewById(R.id.tvLabelSite)).setText(
                (Users.Language == 0 ? "현장 : " : "Site : ") + valueOrEmpty(site));
        ((TextView) labelView.findViewById(R.id.tvLabelItemName)).setText(
                (Users.Language == 0 ? "품목 : " : "Item : ") + valueOrEmpty(partName));
        ((TextView) labelView.findViewById(R.id.tvLabelSpecification)).setText(
                (Users.Language == 0 ? "규격 : " : "Spec : ") + valueOrEmpty(partSpec));
        ((TextView) labelView.findViewById(R.id.tvLabelQuantity)).setText(amountText);
        ((TextView) labelView.findViewById(R.id.tvLabelQrText)).setText(qrText);
        ((ImageView) labelView.findViewById(R.id.imvLabelQr)).setImageBitmap(
                renderQrLabel(qrText, QR_SIZE_DOTS, QR_SIZE_DOTS));
        int widthSpec = View.MeasureSpec.makeMeasureSpec(PRINTER_WIDTH_DOTS, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(LABEL_HEIGHT_DOTS, View.MeasureSpec.EXACTLY);
        labelView.measure(widthSpec, heightSpec);
        labelView.layout(0, 0, PRINTER_WIDTH_DOTS, LABEL_HEIGHT_DOTS);
        Bitmap label = Bitmap.createBitmap(PRINTER_WIDTH_DOTS, LABEL_HEIGHT_DOTS, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(label);
        labelView.draw(canvas);
        return label;
    }

    private String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    private String dateOnly(String value) {
        String dateTime = valueOrEmpty(value).trim();
        int timeStart = dateTime.indexOf(' ');
        return timeStart >= 0 ? dateTime.substring(0, timeStart) : dateTime;
    }

    private String text(String korean, String english) {
        return Users.Language == 0 ? korean : english;
    }

    private String getTagTypeName(int type) {
        switch (type) {
            case 2:
                return Users.Language == 0 ? "비규격" : "Non-standard";
            case 3:
                return Users.Language == 0 ? "스크랩" : "Scrap";
            default:
                return "";
        }
    }

    static byte[] toRaster(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int bytesPerLine = (width + 7) / 8;
        byte[] raster = new byte[bytesPerLine * height];
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1);
            for (int x = 0; x < width; x++) {
                int color = row[x];
                int luminance = (299 * ((color >> 16) & 0xFF)
                        + 587 * ((color >> 8) & 0xFF) + 114 * (color & 0xFF)) / 1000;
                if (((color >>> 24) & 0xFF) >= 128 && luminance < 128) {
                    raster[y * bytesPerLine + (x >> 3)] |= (byte) (0x80 >> (x & 7));
                }
            }
        }
        return raster;
    }

    private void logRasterInkBounds(byte[] raster, int bytesPerLine, int lines) {
        int firstInkRow = -1;
        int lastInkRow = -1;
        for (int row = 0; row < lines; row++) {
            for (int column = 0; column < bytesPerLine; column++) {
                if (raster[row * bytesPerLine + column] != 0) {
                    if (firstInkRow == -1) {
                        firstInkRow = row;
                    }
                    lastInkRow = row;
                    break;
                }
            }
        }
        Log.d(TAG, "raster lines=" + lines + " firstInkRow=" + firstInkRow
                + " lastInkRow=" + lastInkRow);
    }

    private void queuePrintJob(Bitmap label) {
        chunks.clear();
        transmissionStarted = false;
        chunks.add(new Transmission(new byte[]{0x1B, 0x4E, 0x0D, 0x05}, 30L));
        chunks.add(new Transmission(new byte[]{0x1B, 0x4E, 0x04, 0x0A}, 30L));
        chunks.add(new Transmission(new byte[]{0x1F, 0x11, 0x0A}, 30L));

        byte[] raster = toRaster(label);
        int bytesPerLine = (label.getWidth() + 7) / 8;
        int lines = label.getHeight();
        logRasterInkBounds(raster, bytesPerLine, lines);
        chunks.add(new Transmission(new byte[]{
                0x1D, 0x76, 0x30, 0x00,
                (byte) (bytesPerLine & 0xFF), (byte) ((bytesPerLine >> 8) & 0xFF),
                (byte) (lines & 0xFF), (byte) ((lines >> 8) & 0xFF)
        }, 30L));
        for (int offset = 0; offset < raster.length; offset += RASTER_CHUNK_SIZE) {
            int end = Math.min(raster.length, offset + RASTER_CHUNK_SIZE);
            long delay = end == raster.length ? 300L : 20L;
            chunks.add(new Transmission(Arrays.copyOfRange(raster, offset, end), delay));
        }
        chunks.add(new Transmission(new byte[]{
                0x1F, (byte) 0xF0, 0x05, 0x00,
                0x1F, (byte) 0xF0, 0x03, 0x00
        }, 500L));
    }

    private static String toHex(byte[] data) {
        if (data == null) {
            return "";
        }
        StringBuilder output = new StringBuilder(data.length * 2);
        for (byte value : data) {
            output.append(String.format(Locale.ROOT, "%02X", value & 0xFF));
        }
        return output.toString();
    }

    private void status(String message) {
        Log.d(TAG, message);
        mainHandler.post(() -> {
            if (callback != null) {
                callback.onStatus(message);
            }
        });
    }

    private void finish(boolean success, String message) {
        if (finished) {
            return;
        }
        finished = true;
        busy = false;
        stopScan();
        Log.d(TAG, "done success=" + success + " " + message);
        mainHandler.post(() -> {
            if (callback != null) {
                callback.onDone(success, message);
            }
        });
        if (!success) {
            BluetoothGatt activeGatt = gatt;
            gatt = null;
            writeCharacteristic = null;
            mainHandler.post(() -> {
                if (activeGatt != null) {
                    activeGatt.disconnect();
                    activeGatt.close();
                }
            });
        }
    }

    private SharedPreferences preferences() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
