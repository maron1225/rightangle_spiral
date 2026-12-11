package com.dji.rightangle_spiral;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.dji.rightangle_spiral.R;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import dji.common.error.DJIError;
import dji.common.error.DJISDKError;
import dji.sdk.base.BaseComponent;
import dji.sdk.base.BaseProduct;
import dji.sdk.products.Aircraft;
import dji.sdk.sdkmanager.DJISDKInitEvent;
import dji.sdk.sdkmanager.DJISDKManager;

public class ConnectionActivity extends AppCompatActivity implements View.OnClickListener {
    private static final String TAG = ConnectionActivity.class.getName();
    private TextView mTextConnectionStatus;
    private TextView mTextProduct;
    private Button mBtnOpen;
    //private MQTT_Connection mqttConnection;

    private static final String[] REQUIRED_PERMISSION_LIST = new String[]{
            Manifest.permission.BLUETOOTH,
            Manifest.permission.BLUETOOTH_ADMIN,
            Manifest.permission.VIBRATE,
            Manifest.permission.INTERNET,
            Manifest.permission.ACCESS_WIFI_STATE,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_NETWORK_STATE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.CHANGE_WIFI_STATE,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
    };
    private final List<String> missingPermission = new ArrayList<>();
    private final AtomicBoolean isRegistrationInProgress = new AtomicBoolean(false);
    private static final int REQUEST_PERMISSION_CODE = 12345;

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main);

        Log.d(TAG, "onCreate called");
        checkAndRequestPermissions();
        setContentView(R.layout.activity_connection);
        initUI();
        // Register the broadcast receiver for receiving the device connection's changes.
        IntentFilter filter = new IntentFilter();
        filter.addAction(MApplication.DApplication.FLAG_CONNECTION_CHANGE);
        registerReceiver(mReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        // USB接続状態の確認
        checkUsbConnection();
    }

    private void checkUsbConnection() {
        UsbManager usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        if (usbManager != null) {
            for (UsbDevice device : usbManager.getDeviceList().values()) {
                Log.i(TAG, "USB Device: " + device.getDeviceName());
            }
        } else {
            Log.e(TAG, "UsbManager is null");
        }
    }

    private void checkAndRequestPermissions() {
        Log.i(TAG, "Checking permissions");
        for (String eachPermission : REQUIRED_PERMISSION_LIST) {
            if (ContextCompat.checkSelfPermission(this, eachPermission) != PackageManager.PERMISSION_GRANTED) {
                missingPermission.add(eachPermission);
                Log.i(TAG, "Missing permission: " + eachPermission);
            }
        }
        if (!missingPermission.isEmpty()) {
            Log.i(TAG, "Requesting permissions");
            ActivityCompat.requestPermissions(this, missingPermission.toArray(new String[0]), REQUEST_PERMISSION_CODE);
        } else {
            Log.i(TAG, "All permissions granted");
            startSDKRegistration();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Log.i(TAG, "onRequestPermissionsResult called");
        if (requestCode == REQUEST_PERMISSION_CODE) {
            for (int i = 0; i < grantResults.length; i++) {
                if (grantResults[i] == PackageManager.PERMISSION_GRANTED) {
                    missingPermission.remove(permissions[i]);
                    Log.i(TAG, "Permission granted: " + permissions[i]);
                } else {
                    Log.e(TAG, "Permission denied: " + permissions[i]);
                }
            }
            if (missingPermission.isEmpty()) {
                startSDKRegistration();
            } else {
                showToast("Permissions denied: " + missingPermission.toString());
            }
        }
    }

    private void startSDKRegistration() {
        if (isRegistrationInProgress.compareAndSet(false, true)) {
            ExecutorService executor = Executors.newSingleThreadExecutor();
            executor.submit(new Runnable() {
                @Override
                public void run() {
                    showToast("Registering, please wait...");
                    DJISDKManager.getInstance().registerApp(getApplicationContext(), new DJISDKManager.SDKManagerCallback() {
                        @Override
                        public void onRegister(DJIError djiError) {
                            if (djiError == DJISDKError.REGISTRATION_SUCCESS) {
                                Log.i(TAG, "Registration Success");
                                DJISDKManager.getInstance().startConnectionToProduct();
                                showToast("Register Success");
                                // SDKの初期化後に製品情報を取得
                                BaseProduct product = MApplication.DApplication.getProductInstance();
                                if (product != null) {
                                    Log.i(TAG, "Product Connected: " + product.getModel().getDisplayName());
                                } else {
                                    Log.e(TAG, "No product connected");
                                }
                            } else {
                                Log.e(TAG, "Registration Failed: " + djiError.getDescription());
                                showToast("Register SDK fails, check network is available");
                            }
                        }

                        @Override
                        public void onProductDisconnect() {
                            Log.d(TAG, "Product Disconnected");
                            showToast("Product Disconnected");
                            // デバッグログを追加
                            Log.d(TAG, "Broadcast sent: Product Disconnected");
                            Intent intent = new Intent(MApplication.DApplication.FLAG_CONNECTION_CHANGE);
                            intent.setPackage(getPackageName());
                            sendBroadcast(intent);
                        }

                        @Override
                        public void onProductConnect(BaseProduct baseProduct) {
                            Log.d(TAG, "Product Connected: " + baseProduct.getModel().getDisplayName());
                            showToast("Product Connected");
                            // デバッグログを追加
                            Log.d(TAG, "Broadcast sent: Product Connected");
                            Intent intent = new Intent(MApplication.DApplication.FLAG_CONNECTION_CHANGE);
                            intent.setPackage(getPackageName());
                            sendBroadcast(intent);
                        }

                        @Override
                        public void onProductChanged(BaseProduct baseProduct) {
                            Log.d(TAG, "Product Changed: " + (baseProduct != null ? baseProduct.getModel().getDisplayName() : "null"));
                        }

                        @Override
                        public void onComponentChange(BaseProduct.ComponentKey componentKey, BaseComponent oldComponent, BaseComponent newComponent) {
                            if (newComponent != null) {
                                newComponent.setComponentListener(new BaseComponent.ComponentListener() {
                                    @Override
                                    public void onConnectivityChange(boolean isConnected) {
                                        Log.d(TAG, "Component Connectivity Changed: " + isConnected);
                                    }
                                });
                            }
                            Log.d(TAG, "Component Changed: " + componentKey);
                        }

                        @Override
                        public void onInitProcess(DJISDKInitEvent djisdkInitEvent, int i) {}

                        @Override
                        public void onDatabaseDownloadProgress(long l, long l1) {}
                    });
                }
            });
            executor.shutdown();
        }
    }

    private void initUI() {
        mTextConnectionStatus = findViewById(R.id.text_connection_status);
        mTextProduct = findViewById(R.id.text_product_info);
        mBtnOpen = findViewById(R.id.btn_open);
        mBtnOpen.setOnClickListener(this);
        mBtnOpen.setEnabled(false);
        Log.d(TAG, "UI initialized");
    }

    protected BroadcastReceiver mReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "Broadcast received: " + intent.getAction());
            refreshSDKRelativeUI();
        }
    };

    private void refreshSDKRelativeUI() {
        BaseProduct mProduct = MApplication.DApplication.getProductInstance();
        Log.i(TAG, "Product instance: " + (mProduct != null ? (mProduct.getModel() != null ? mProduct.getModel().getDisplayName() : "Model is null") : "null"));

        if (null != mProduct && mProduct.isConnected()) {
            Log.v(TAG, "refreshSDK: True");

            // 3秒遅延させる
            new Thread(() -> {
                try {
                    Thread.sleep(3000); // 3秒（3000ミリ秒）遅延
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }

                runOnUiThread(() -> {
                    mBtnOpen.setEnabled(true);
                    String str = mProduct instanceof Aircraft ? "DJIAircraft" : "DJIHandHeld";
                    mTextConnectionStatus.setText("Status: " + str + " connected");

                    if (null != mProduct.getModel()) {
                        mTextProduct.setText("" + mProduct.getModel().getDisplayName());
                    } else {
                        mTextProduct.setText(R.string.product_information);
                    }
                });
            }).start();

        } else {
            Log.v(TAG, "refreshSDK: False");
            mBtnOpen.setEnabled(false);
            mTextProduct.setText(R.string.product_information);
            mTextConnectionStatus.setText(R.string.connection_loose);
        }
    }
    @Override
    public void onClick(View v) {
        if (v.getId() == R.id.btn_open) {
            Intent intent = new Intent(this, MainActivity.class);
            //ボタン押されたらメイン画面へ遷移,Main.class立ち上げたらMainの画面呼び出すって流れ
            startActivity(intent);
        }
    }

    private void showToast(final String toastMsg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(getApplicationContext(), toastMsg, Toast.LENGTH_LONG).show();
            }
        });
    }
}

