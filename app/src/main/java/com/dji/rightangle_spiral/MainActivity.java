package com.dji.rightangle_spiral;

import static com.dji.rightangle_spiral.R.id.buttonControllerControl;

import android.graphics.SurfaceTexture;
import android.os.Bundle;
import android.util.Log;
import android.view.TextureView;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

// 映像関連
import dji.sdk.camera.Camera;
import dji.sdk.camera.VideoFeeder;
import dji.sdk.codec.DJICodecManager;
import dji.sdk.products.Aircraft;
import dji.sdk.base.BaseProduct;
import dji.sdk.sdkmanager.DJISDKManager;


public class MainActivity extends AppCompatActivity implements TextureView.SurfaceTextureListener {
    private DroneHelper droneHelper;
    private static final String TAG = "MainActivity";
    private TextureView mVideoSurface;
    private DJICodecManager mCodecManager = null;
    private final java.util.concurrent.atomic.AtomicBoolean isClamping =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    // ★ 実際に使う値（設定で上書きされる）=====
    private static final float TARGET_ALTITUDE_M =3.0f;     // 目標高度 [m]
    private static final float RECT_BASE_LEN_M = 2.0f;     // 1本目の距離[m]（k=1,2,3..で増やす）
    private static final float recTotalTimeSec = 1300.0f;// 探索の総時間（秒）
    private static final int   recArms         = 30;        // 本数1
    private static final float recSpeedMs      = 2.0f;  // 直進速度
    private static final float recStepLenM     = 1.2f;// 伸びる長さ（1本あたり）（k=1,2,3..で増やす）


    // 映像データを受け取るリスナー
    private final VideoFeeder.VideoDataListener mReceivedVideoDataListener = (videoBuffer, size) -> {
        if (mCodecManager != null) {
            // H.264データをデコーダに渡して画面に描画
            mCodecManager.sendDataToDecoder(videoBuffer, size);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        droneHelper = new DroneHelper(); //dronHelperインスタンス

        // ドローン映像を表示するレイアウト（TextureView）を使う
        setContentView(R.layout.activity_main);

        droneHelper.init();

        mVideoSurface = findViewById(R.id.texture_view_video);
        if (mVideoSurface != null) {
            mVideoSurface.setSurfaceTextureListener(this);
        } else {
            Log.e(TAG, "TextureView is null");
        }

        // Startボタンの設定
        Button startButton = findViewById(R.id.button_start);
        if (startButton != null) {
            startButton.setOnClickListener(this::showStartMenu);
        } else {
            Log.e(TAG, "Start button is null");
        }
        // Stopボタンの設定
        Button stopButton = findViewById(R.id.button_stop);
        if (stopButton != null) {
            stopButton.setOnClickListener(v -> droneHelper.stopAutoFlight());
        } else {
            Log.e(TAG, "Stop button is null");
        }
        //emergencyボタンの設定 まだ未設定。
        Button buttonControllerControl = findViewById(R.id.buttonControllerControl);//ボタンの設置
        buttonControllerControl.setOnClickListener(v -> enableControllerControl());
        if (stopButton != null) {
            stopButton.setOnClickListener(v ->droneHelper.emergencyGiveBackToRc());
        } else {
            Log.e(TAG, "Emergency button is null");
        }
    }

    // ==== 映像プレビューの初期化 ====
    private void initPreviewer() {
        BaseProduct product = DJISDKManager.getInstance().getProduct();

        if (product == null || !product.isConnected()) {
            showToast("機体が接続されていません");
            Log.e(TAG, "Product is null or not connected");
            return;
        }

        // カメラ取得（Mini2はAircraft）
        Camera camera;//カメラを入れるための変数を用意
        if (product instanceof Aircraft) { //productがaircraft型かどうかチェック
            camera =((Aircraft) product).getCamera(); //デバイスからカメラを取得
        } else {
            camera = product.getCamera();
        }

        if (camera == null) {//カメラが取得できなかった場合
            showToast("カメラが見つかりません");
            Log.e(TAG, "Camera is null");
            return;
        }

        // PrimaryVideoFeed から映像を受信
        VideoFeeder.getInstance().getPrimaryVideoFeed().addVideoDataListener(mReceivedVideoDataListener);
        Log.i(TAG, "VideoDataListener added");
    }

    private void uninitPreviewer() {
        try {
            VideoFeeder.getInstance()
                    .getPrimaryVideoFeed()
                    .removeVideoDataListener(mReceivedVideoDataListener);
            Log.i(TAG, "VideoDataListener removed");
        } catch (Exception e) {
            Log.e(TAG, "uninitPreviewer exception: " + e.getMessage());
        }

        if (mCodecManager != null) {
            mCodecManager.cleanSurface();
            mCodecManager.destroyCodec();
            mCodecManager = null;
        }
    }

    // ==== TextureView.SurfaceTextureListener 実装 ====
    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture surface, int width, int height) {
        Log.i(TAG, "onSurfaceTextureAvailable: " + width + "x" + height);
        // SurfaceTexture が準備できたらデコーダを作る
        if (mCodecManager == null) {
            mCodecManager = new DJICodecManager(this, surface, width, height);
        }
        // 機体接続済みならプレビュー開始
        initPreviewer();
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture surface, int width, int height) {
        Log.i(TAG, "onSurfaceTextureSizeChanged: " + width + "x" + height);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
        Log.i(TAG, "onSurfaceTextureDestroyed");
        uninitPreviewer();
        return false;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {
        // フレーム更新ごとに呼ばれる（特に何もしなくてもOK）
    }

    // 画面が表示状態に戻った時に呼ばれる 映像表示の再開など
    @Override
    protected void onResume() {
        super.onResume();
        if (mVideoSurface != null && mVideoSurface.isAvailable()) {
            onSurfaceTextureAvailable(mVideoSurface.getSurfaceTexture(),
                    mVideoSurface.getWidth(), mVideoSurface.getHeight());
        }
    }

    //アプリが「裏に回るとき」に呼ばれる　映像受信停止　リスナー解除など
    @Override
    protected void onPause() {
        uninitPreviewer();
        super.onPause();
    }

    //Activity（画面）が完全に破棄されるときに呼ばれる後片付け用の処理
    @Override
    protected void onDestroy() {
        droneHelper.release();
        super.onDestroy();
    }

    private void showToast(final String msg) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show());
    }

    private void showStartMenu(android.view.View anchor) {
        PopupMenu popup = new PopupMenu(MainActivity.this, anchor);
        // res/menu/start_menu.xml を読み込む
        popup.getMenuInflater().inflate(R.menu.popup_menu, popup.getMenu());

        popup.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if(id == R.id.menu_spiral) {
                //螺旋軌道(速度一定)
                startSpiralFlight();
                return true;
            }
            return false;
        });
        popup.show();
    }

    private void enableControllerControl() {
        // バーチャルスティックモードを終了
        droneHelper.exitVirtualStickMode();
        Log.i("DroneControl", "Exited virtual stick mode, controller control enabled");
    }



    // =========================
    // スパイラル開始
    // =========================
    private void startSpiralFlight() {

        droneHelper.startSpiralFlightRight(
                TARGET_ALTITUDE_M,
                RECT_BASE_LEN_M,
                recTotalTimeSec,
                recArms,
                recSpeedMs,
                recStepLenM,
                () -> {
                    Log.i(TAG, "Spiral finished");

                    droneHelper.stopSpiralSafely(() -> {
                        Log.i(TAG, "Spiral stopped");
                        droneHelper.land();
                    });
                }
        );
    }

}