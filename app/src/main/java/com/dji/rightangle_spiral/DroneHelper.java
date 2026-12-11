package com.dji.rightangle_spiral;
import static android.content.ContentValues.TAG;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import dji.common.error.DJIError;
import dji.common.flightcontroller.FlightControllerState;
import dji.common.flightcontroller.virtualstick.FlightControlData;
import dji.common.flightcontroller.virtualstick.FlightCoordinateSystem;
import dji.common.flightcontroller.virtualstick.RollPitchControlMode;
import dji.common.flightcontroller.virtualstick.VerticalControlMode;
import dji.common.flightcontroller.virtualstick.YawControlMode;
import dji.common.gimbal.Rotation;
import dji.common.gimbal.RotationMode;
import dji.common.util.CommonCallbacks;
import dji.sdk.base.BaseProduct;
import dji.sdk.flightcontroller.FlightController;
import dji.sdk.gimbal.Gimbal;
import dji.sdk.products.Aircraft;
import dji.sdk.remotecontroller.RemoteController;
import dji.sdk.sdkmanager.DJISDKManager;

public class DroneHelper {//setVerticalModeToVelocityで制御モードにした後にsendMovementCommandで制御データを送信
    private static final int GIMBAL_FORWARD = 0;
    private static final int GIMBAL_DOWN = 1;
    private int gimbalAction;

    private FlightController flightController;
    private RemoteController remoteController;

    // ===== 直角螺旋（Rectangular Spiral）用 =====
    private static volatile boolean isRectSpiralRunning = false;
    private static final float RECT_DT_SEC = 0.1f;         // 送信周期[s]
    private static final float RECT_YAW_RATE_DPS = 45.0f;  // 回頭角速度[deg/s]
    private static final long  RECT_SETTLE_MS = 300;       // 停止→回頭前の待ち
    private enum    RectEntryMode { ENTRY1_AXIS, ENTRY2_ROT45 }// 追加：第2エントリー開始フラグ
    private static final float INV_SQRT2 = 0.70710678f;// 45°移動のため




    public DroneHelper() {
        gimbalAction = GIMBAL_FORWARD;
    }
    //flightcontrollerの取得
    public void init() {
        initFlightController();
    }

    private void initFlightController() {
        BaseProduct product = DJISDKManager.getInstance().getProduct();
        if (!(product instanceof Aircraft)) return;
        Aircraft aircraft = (Aircraft) product;
        flightController = aircraft.getFlightController();
        remoteController = aircraft.getRemoteController();

        if (flightController == null) {
            Log.e(TAG, "FlightController is null");
            return;
        }
        Log.i(TAG, "FlightController initialized");
    }
    public boolean getVirtualStickMode() {//仮想スティックモードの取得
        FlightController flightController = fetchFlightController();
        return flightController.isVirtualStickAdvancedModeEnabled();
    }

    public FlightController  fetchFlightController() {//コントローラ状況の取得
        BaseProduct product = DJISDKManager.getInstance().getProduct();
        if (product == null) {
            return null;
        }
        if (product instanceof Aircraft) {
            return ((Aircraft) product).getFlightController();
        }
        return null;
    }

    // onDestroyの代わり　Activity（画面）が完全に破棄されるときに呼ばれる後片付け用の処理
    public void release() {
        if (flightController != null) {
            flightController.setStateCallback(null);
            flightController = null;
        }
        Log.i("DroneHelper", "Resources released");
    }
    public void setVerticalModeToVelocity() {//飛行コントローラの取得及びコントローラの制御モードの設定　すべての各制御モード(垂直、ヨー、ロールピッチ)が指定可能なモード
        //Enter virtual stick mode with some default settings
        FlightController flightController = fetchFlightController();
        if (flightController == null) {
            Log.e("DroneHelper", "setVerticleModeToVelocity failed: Can't fetch FC");
            return;
        }
        flightController.setVerticalControlMode(VerticalControlMode.VELOCITY);//速度の制御ができるモードにしている
        flightController.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
        flightController.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
        flightController.setRollPitchCoordinateSystem(FlightCoordinateSystem.BODY);

        flightController.setVirtualStickModeEnabled(true, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onResult(DJIError djiError) {
                if (djiError == null) {
                    Log.d("DroneHelper", "Virtual Stick Mode successfully set");
                } else {
                    Log.e("DroneHelper", "Virtual Stick Mode set failed: " + djiError.getDescription());
                }
            }
        });
    }


    public boolean setVerticalModeToAbsoluteHeight() {//AbsoluteHeight=絶対距離、指定高度を維持し制御を行うモード
        FlightController flightController = fetchFlightController();
        if (flightController == null) {
            Log.e("DroneHelper", "setVerticalModeToAbsoluteHeight failed: Can't fetch FC");
            return false;
        }
        flightController.setVerticalControlMode(VerticalControlMode.POSITION);
        flightController.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
        flightController.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
        flightController.setRollPitchCoordinateSystem(FlightCoordinateSystem.BODY);

        flightController.setVirtualStickModeEnabled(true, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onResult(DJIError djiError) {
                if (djiError == null) {
                    Log.d("DroneHelper", "Virtual Stick Mode successfully set");
                } else {
                    Log.e("DroneHelper", "Virtual Stick Mode set failed: " + djiError.getDescription());
                }
            }
        });
        return true;
    }


    public boolean sendMovementCommand(FlightControlData flightControlData) {//制御データ(前進、後退、左右の旋回）の送信(ここでは送信だけ、数値の指定はmoveVxVyYawrateVzで行う)
        FlightController flightController = fetchFlightController();//飛行コントローラ情報を取得
        if (flightController == null) {
            Log.e("DroneHelper", "sendMovementCommand failed: Can't fetch FC");
            return false;
        }
        flightController.setVirtualStickAdvancedModeEnabled(true);
        flightController.sendVirtualStickFlightControlData(flightControlData, djiError -> {
            if (djiError != null) {
                Log.e("DroneHelper", "sendMovementCommand failed: " + djiError.getDescription());
            }
        });
        return true;
    }

    //離陸
    public void takeoff() {
        FlightController fc = fetchFlightController();
        if (fc == null) return;

        fc.startTakeoff(error -> {
            if (error != null) {
                Log.e(TAG, "Takeoff error: " + error.getDescription());
            } else {
                Log.i(TAG, "Takeoff success");
            }
        });
    }

    //ドローンが指定した高度まで上がるのを監視して、到達したら次の処理を実行するコード
    public void waitForTakeoff(float targetAlt, Runnable onReached) {

        FlightController fc = fetchFlightController();
        if (fc == null) return;

        Handler handler = new Handler(Looper.getMainLooper());

        Runnable checker = new Runnable() {
            @Override
            public void run() {

                float currentAlt =
                        fc.getState().getAircraftLocation().getAltitude();

                Log.i(TAG, "Current Alt: " + currentAlt);

                if (currentAlt >= targetAlt) {

                    // 停止
                    FlightControlData stop =
                            new FlightControlData(0, 0, 0, 0);

                    fc.sendVirtualStickFlightControlData(stop, null);

                    handler.post(onReached);

                } else {

                    // 上昇
                    FlightControlData up =
                            new FlightControlData(
                                    0,
                                    0,
                                    0,
                                    1.0f
                            );

                    fc.sendVirtualStickFlightControlData(up, error -> {
                        if (error != null) {
                            Log.e(TAG, error.getDescription());
                        }
                    });

                    handler.postDelayed(this, 200);
                }
            }
        };

        handler.post(checker);
    }

    //軌道の停止処理
    public void stopSpiralSafely(Runnable onStopped) {

        FlightController fc = fetchFlightController();
        if (fc == null) return;

        fc.sendVirtualStickFlightControlData(
                new FlightControlData(0f, 0f, 0f, 0f),
                null
        );

        fc.setVirtualStickModeEnabled(false, err -> {
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (onStopped != null) onStopped.run();
            }, 500);
        });
    }

    //着陸処理
    public void land() {
        FlightController fc = fetchFlightController();
         if (fc == null) return;
         fc.startLanding(djiError -> {
             if (djiError != null) {
                 Log.e(TAG, "Landing failed: " + djiError.getDescription());
             } else {
                 Log.i(TAG, "Landing started");
             }
         });
    }

    // ============================================================================================
    // 緊急解除メソッド アプリ操作をやめてコンローラに操作を戻す　emergencyボタンに設置する
    // ============================================================================================
    public void emergencyGiveBackToRc() {

        isRectSpiralRunning = false;
        FlightController fc = fetchFlightController();
        if (fc == null) return;

        fc.setVirtualStickModeEnabled(false, djiError -> {
            if (djiError != null) {
                Log.e("DroneHelper", "Failed to disable virtual stick: " + djiError.getDescription());
            } else {
                Log.i("DroneHelper", "Virtual stick disabled → RC control restored");

                fc.sendVirtualStickFlightControlData(
                        new FlightControlData(0f, 0f, 0f, 0f),
                        null
                );
            }
        });
    }

    public void exitVirtualStickMode() {//仮想スティックモードからの離脱、緊急時など手動操作を行う際に使用
        setVirtualStickMode(false);
    }

    public void setVirtualStickMode(boolean modeEnabled) {//仮想スティックモードからの離脱、緊急時など手動操作を行う際に使用
        //modeEnabled -> true: Enable virtual stick mode, false: Disable virtual stick mode
        FlightController flightController = fetchFlightController();//フライトコントロールデータ→機体の状態？毎回メソッドで取ってきてる
        if (flightController == null) {
            Log.e("DroneHelper", "exitVirtualStickMode failed: Can't fetch FC");
            return;
        }
        //flightController.setVirtualStickModeEnabled(false, djiError -> {
        flightController.setVirtualStickModeEnabled(modeEnabled, djiError -> {
            if (djiError == null) {
                Log.d("DroneHelper", "Exited Virtual Stick Mode Exit successfully");
            } else {
                Log.e("DroneHelper", "Exit Virtual Stick Mode Exit failed: " + djiError.getDescription());
            }
        });
    }

    // =====================================================================
    // ここからフライト停止（着陸）着陸ボタンに設置する、どのような動作中でも着陸する
    // ======================================================================
    public void stopAutoFlight() {
        new Thread(() -> {
            BaseProduct product = DJISDKManager.getInstance().getProduct();
            if (!(product instanceof Aircraft) || !product.isConnected()) {
                Log.e(TAG, "No aircraft connected");
                return;
            }

            Aircraft aircraft = (Aircraft) product;
            FlightController flightController = aircraft.getFlightController();

            if (flightController == null) {
                Log.e(TAG, "FlightController is null");
                return;
            }

            try {
                // ===== 1. 仮想スティック中なら停止 =====
                flightController.sendVirtualStickFlightControlData(
                        new FlightControlData(0f, 0f, 0f, 0f),
                        null
                );

                // ===== 2. 着陸 =====
                flightController.startLanding(djiError -> {
                    if (djiError != null) {
                        Log.e(TAG, "Landing error: " + djiError.getDescription());
                    } else {
                        Log.i(TAG, "Landing command sent by stopAutoFlight");
                    }
                });

                // 着陸完了まで待機（環境に応じて調整）
                Thread.sleep(10000);

                // ===== 3. 仮想スティック無効化 =====
                flightController.setVirtualStickModeEnabled(false, djiError -> {
                    if (djiError != null) {
                        Log.e(TAG, "Disable virtual stick failed: " + djiError.getDescription());
                    } else {
                        Log.i(TAG, "Virtual stick disabled by stopAutoFlight");
                    }
                });

            } catch (InterruptedException e) {
                Log.e(TAG, "stopAutoFlight thread interrupted: " + e.getMessage());
            }
        }).start();
    }

    // ============================================================
    // ★ VS送信
    // ============================================================
    private void sendVS(float vx, float vy, float yawRate, float vz) {
        if (flightController == null) return;

        // FlightControlData(pitch, roll, yaw, vertical)
        // ※GROUND + VELOCITY 前提：pitch=vx, roll=vy
        FlightControlData data = new FlightControlData(vx, vy, yawRate, vz);

        flightController.sendVirtualStickFlightControlData(data, err -> {
            if (err != null) Log.e(TAG, "sendVS error: " + err.getDescription());
        });
    }

    // ============================================================
    // ★ 終了：着陸（時間停止・異常停止用）
    // ============================================================
    private void endMissionLand(String reason) {
        Log.i(TAG, "endMissionLand: " + reason);

        // 多重呼び出し防止
        if (!isRectSpiralRunning) {
            // 既にfalseでも「着陸だけしたい」ことがあるので続行してOK
        }
        isRectSpiralRunning = false;

        if (flightController == null) return;

        // まずVS停止
        sendVS(0f, 0f, 0f, 0f);

        // VS無効化してから着陸
        flightController.setVirtualStickModeEnabled(false, e -> {
            if (e != null) Log.e(TAG, "Disable VS error: " + e.getDescription());

            flightController.startLanding(err -> {
                if (err != null) Log.e(TAG, "startLanding error: " + err.getDescription());
                else Log.i(TAG, "Landing started");
            });
        });
    }


    // ============================================================
    // ★ Virtual Stick 設定→ワーカー開始
    // ============================================================
    public void startSpiralFlightRight(
            float targetAltitude,
            float RECT_BASE_LEN_M,// 1本目の距離[m]（k=1,2,3..で増やす）
            float recTotalTimeSec,// 探索の総時間（秒）
            int   recArms, // 本数1
            float recSpeedMs,// 直進速度
            float recStepLenM,// 伸びる長さ（1本あたり）（k=1,2,3..で増やす）
            Runnable onFinished
    ){

        if(flightController == null){
            Log.e(TAG,"FlightController is null");
            return;
        }

        if (!flightController.getState().isFlying()) {
            takeoff();
        }
        // =====================================================
        // ★ ② 制御モード設定
        // =====================================================
        flightController.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
        flightController.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
        flightController.setVerticalControlMode(VerticalControlMode.VELOCITY);
        flightController.setRollPitchCoordinateSystem(FlightCoordinateSystem.GROUND);

        flightController.setVirtualStickModeEnabled(true, Djierr -> {
            if (Djierr != null) {
                Log.e(TAG, "RectSpiral VS enable failed: " + Djierr.getDescription());
                endMissionLand("VS enable failed");
                return;
            }

            waitForTakeoff(targetAltitude, () -> {
                // =====================================================
                // ★ ① Home更新（ここに入れるのが正解）
                // =====================================================
                flightController.setHomeLocationUsingAircraftCurrentLocation(err -> {
                    if (err != null) {
                        Log.e(TAG, "Home update failed: " + err.getDescription());
                        endMissionLand("Home update failed");
                        return;
                    }

                    Log.i(TAG, "Home updated -> configuring VirtualStick");



                        Log.i(TAG, "RectSpiral VS enabled -> start worker thread");

                        new Thread(() -> {
                            boolean timeExpired = false;

                            // ★ 2エントリー制御
                            RectEntryMode mode = RectEntryMode.ENTRY1_AXIS;
                            int dir = 0;        // 0..3
                            int legCount = 0;   // ENTRY1用
                            int legCount2 = 0;  // ENTRY2用（必要なら別管理）

                            // ★ ミッション時間は最初から最後まで継続（leg到達で止めない）
                            final long missionStartMs = SystemClock.elapsedRealtime();
                            final long missionLimitMs = (long) (recTotalTimeSec * 1000);

                            try {
                                sendVS(0f, 0f, 0f, 0f);
                                Thread.sleep(RECT_SETTLE_MS);

                                while (isRectSpiralRunning) {

                                    // ---- 時間停止判定（唯一の終了条件にする）----
                                    if ((SystemClock.elapsedRealtime() - missionStartMs) >= missionLimitMs) {
                                        timeExpired = true;
                                        break;
                                    }

                                    // =========================================================
                                    // (A) ENTRY1：軸平行の四角螺旋
                                    // =========================================================
                                    if (mode == RectEntryMode.ENTRY1_AXIS) {

                                        // ★ legが最大に来たら「時間は止めず」に原点へ戻って ENTRY2へ
                                        if (legCount >=recArms ) {
                                            Log.i(TAG, "ENTRY1 reached RECT_MAX_LEGS -> GoHome to start, then ENTRY2");
                                            goHomeBackAndCancelBeforeLanding();   // ←着陸しそうならキャンセルしてホバ
                                            // GoHome中はVSが無効化されているので、再度VS有効化してからENTRY2へ
                                            enableVsBlocking();                   // ←同期的にVSを再有効化
                                            mode = RectEntryMode.ENTRY2_ROT45;
                                            dir = 0;
                                            continue; // 次ループへ
                                        }

                                        // 1,1,2,2,3,3...
                                        int k = (legCount / 2) + 1;
                                        float len = RECT_BASE_LEN_M + (k - 1) * recStepLenM;
                                        long legTimeMs = (long) ((len / recSpeedMs) * 1000.0);

                                        float vx = 0f, vy = 0f;
                                        switch (dir) {
                                            case 0: vx =  recSpeedMs; vy = 0f; break; // +X
                                            case 1: vx = 0f; vy =  recSpeedMs; break; // +Y
                                            case 2: vx = -recSpeedMs; vy = 0f; break; // -X
                                            case 3: vx = 0f; vy = -recSpeedMs; break; // -Y
                                        }

                                        Log.i(TAG, "ENTRY1 leg=" + legCount + " dir=" + dir + " len=" + len + "m");

                                        // 直進（yawRate=0）
                                        long t0 = SystemClock.elapsedRealtime();
                                        while (isRectSpiralRunning && (SystemClock.elapsedRealtime() - t0) < legTimeMs) {
                                            if ((SystemClock.elapsedRealtime() - missionStartMs) >= missionLimitMs) {
                                                timeExpired = true;
                                                break;
                                            }
                                            sendVS(vx, vy, 0f, 0f);
                                            Thread.sleep((long) (RECT_DT_SEC * 1000));
                                        }
                                        if (!isRectSpiralRunning || timeExpired) break;

                                        // 停止→回頭
                                        sendVS(0f, 0f, 0f, 0f);
                                        Thread.sleep(RECT_SETTLE_MS);
                                        rotateYawDeg(90.0f, RECT_YAW_RATE_DPS);

                                        dir = (dir + 1) % 4;
                                        legCount++;
                                        continue;
                                    }

                                    // =========================================================
                                    // (B) ENTRY2：45°回転した四角螺旋（NE/NW/SW/SEへ進む）
                                    // =========================================================
                                    if (mode == RectEntryMode.ENTRY2_ROT45) {
                                        int recArms2 = recArms+2;
                                        // ★ 本数チェック（case2の終了条件）
                                        if (legCount2 >= recArms2) {
                                            Log.i(TAG, "ENTRY2 reached RECT2_MAX_LEGS -> landing");
                                            timeExpired = true;   // ← 終了扱い
                                            break;
                                        }

                                        // ENTRY2の拡大ルール（例：1,1,2,2,3,3...はそのまま）
                                        int k2 = (legCount2 / 2) + 1;
                                        float len2 = RECT_BASE_LEN_M + (k2 - 1) *recStepLenM ;
                                        long legTimeMs2 = (long) ((len2 / recSpeedMs) * 1000.0);

                                        // 対角方向：速度の合成（大きさがRECT_SPEED_MSになるように /sqrt(2)）
                                        float s = recSpeedMs* INV_SQRT2;
                                        float vx = 0f, vy = 0f;
                                        switch (dir) {
                                            case 0: vx =  s; vy =  s; break; // NE
                                            case 1: vx = -s; vy =  s; break; // NW
                                            case 2: vx = -s; vy = -s; break; // SW
                                            case 3: vx =  s; vy = -s; break; // SE
                                        }

                                        Log.i(TAG, "ENTRY2 leg=" + legCount2 + " dir=" + dir + " len=" + len2 + "m (rot45)");

                                        long t0 = SystemClock.elapsedRealtime();
                                        while (isRectSpiralRunning && (SystemClock.elapsedRealtime() - t0) < legTimeMs2) {
                                            // ★ 時間終了チェック
                                            if ((SystemClock.elapsedRealtime() - missionStartMs) >= missionLimitMs) {
                                                Log.i(TAG, "ENTRY2 time expired");
                                                timeExpired = true;
                                                break;
                                            }

                                            sendVS(vx, vy, 0f, 0f);
                                            Thread.sleep((long) (RECT_DT_SEC * 1000));
                                        }
                                        if (!isRectSpiralRunning || timeExpired) break;

                                        sendVS(0f, 0f, 0f, 0f);
                                        Thread.sleep(RECT_SETTLE_MS);
                                        rotateYawDeg(90.0f, RECT_YAW_RATE_DPS);

                                        dir = (dir + 1) % 4;
                                        legCount2++;
                                    }
                                }

                            } catch (InterruptedException e) {
                                Log.w(TAG, "RectSpiral worker interrupted");
                                timeExpired = true;
                            } finally {
                                // ★終了条件は時間（または外部停止）だけ
                                if (!isRectSpiralRunning) {
                                    endMissionLand("Stopped externally");
                                } else if (timeExpired) {
                                    endMissionLand("Time expired");
                                } else {
                                    endMissionLand("Exited unexpectedly");
                                }
                            }
                            if (onFinished != null) { onFinished.run(); }
                        }).start();
                });
            });
        });
    }

    // ------------------------------------------------------------
    // ★ VSを“同期的に”有効化（ENTRY2に入る前に確実にVSを戻す）
    // ------------------------------------------------------------
    private void enableVsBlocking() throws InterruptedException {
        if (flightController == null) return;

        flightController.setRollPitchControlMode(RollPitchControlMode.VELOCITY);
        flightController.setYawControlMode(YawControlMode.ANGULAR_VELOCITY);
        flightController.setVerticalControlMode(VerticalControlMode.VELOCITY);
        flightController.setRollPitchCoordinateSystem(FlightCoordinateSystem.GROUND);

        // ★ リトライ（RTH解除の反映が遅れて “going home” が残ることがある）
        int maxTry = 10;
        for (int i = 0; i < maxTry && isRectSpiralRunning; i++) {

            final Object lock = new Object();
            final boolean[] ok = {false};
            final String[] errMsg = {null};

            flightController.setVirtualStickModeEnabled(true, err -> {
                if (err != null) {
                    errMsg[0] = err.getDescription();
                    ok[0] = false;
                } else {
                    ok[0] = true;
                }
                synchronized (lock) { lock.notifyAll(); }
            });

            synchronized (lock) { lock.wait(1500); }

            if (ok[0]) {
                Log.i(TAG, "Re-enable VS OK");
                return;
            } else {
                Log.w(TAG, "Re-enable VS try " + (i+1) + " failed: " + errMsg[0]);
                // “going home” が残ってる間は少し待つ
                Thread.sleep(600);
            }
        }

        endMissionLand("Re-enable VS failed after retries");
    }

    //  90度回頭（その場旋回）
    private void rotateYawDeg(float deg, float yawRateDps) throws InterruptedException {
        if (!isRectSpiralRunning) return;

        long yawTimeMs = (long) ((Math.abs(deg) / Math.abs(yawRateDps)) * 1000.0);
        float sign = (deg >= 0) ? 1f : -1f;

        long t0 = SystemClock.elapsedRealtime();
        while (isRectSpiralRunning && (SystemClock.elapsedRealtime() - t0) < yawTimeMs) {
            sendVS(0f, 0f, sign * yawRateDps, 0f);
            Thread.sleep((long) (DroneHelper.RECT_DT_SEC * 1000));
        }

        sendVS(0f, 0f, 0f, 0f);
        Thread.sleep(DroneHelper.RECT_SETTLE_MS);
    }

    // ------------------------------------------------------------
    // ★ GoHomeで開始位置へ戻る → 下降に入ったらキャンセルしてホバ
    //    ※ GO_DOWN_TO_GROUND をトリガにするのがポイント
    // ------------------------------------------------------------
    private void goHomeBackAndCancelBeforeLanding() throws InterruptedException {
        if (flightController == null) return;
        if (!isRectSpiralRunning) return;

        // VS停止してからGoHomeへ
        sendVS(0f, 0f, 0f, 0f);

        // VS無効化（RTHに渡す）
        final Object lock = new Object();
        final boolean[] goHomeStarted = {false};

        flightController.setVirtualStickModeEnabled(false, e -> {
            if (e != null) Log.e(TAG, "Disable VS before GoHome error: " + e.getDescription());

            flightController.startGoHome(err -> {
                if (err != null) {
                    Log.e(TAG, "startGoHome error: " + err.getDescription());
                } else {
                    Log.i(TAG, "GoHome started");
                    goHomeStarted[0] = true;
                }
                synchronized (lock) { lock.notifyAll(); }
            });
        });

        synchronized (lock) { lock.wait(4000); }
        if (!goHomeStarted[0]) {
            Log.e(TAG, "GoHome did not start -> fallback land");
            endMissionLand("GoHome start failed");
            return;
        }

        // --- ここが重要：状態反映待ち（直後は NOT_EXECUTING が出やすい） ---
        Thread.sleep(800);

        // GO_DOWN_TO_GROUND を待つ（＝ホーム到達して下降を始めた合図）
        // タイムアウトしたら「強制キャンセル」に倒す
        long tStart = SystemClock.elapsedRealtime();
        long timeoutMs = 60_000; // 60秒（必要に応じて調整）

        boolean canceled = false;

        while (isRectSpiralRunning && (SystemClock.elapsedRealtime() - tStart) < timeoutMs) {
            FlightControllerState st = flightController.getState();
            if (st == null) {
                Thread.sleep(200);
                continue;
            }

            dji.common.flightcontroller.GoHomeExecutionState gh = st.getGoHomeExecutionState();
            Log.i(TAG, "GoHome state=" + gh);

            if (gh == dji.common.flightcontroller.GoHomeExecutionState.GO_DOWN_TO_GROUND) {
                Log.i(TAG, "GoHome reached home -> cancelGoHome before landing");
                canceled = cancelGoHomeBlocking(4000);
                break;
            }

            Thread.sleep(200);
        }

        // タイムアウトや状態が取れない場合でも、着陸を避けたいのでキャンセルを試す
        if (!canceled) {
            Log.w(TAG, "GoHome state did not reach GO_DOWN_TO_GROUND -> try cancelGoHome anyway");
            cancelGoHomeBlocking(4000);
        }

        // --- ここが重要：RTH中フラグが消えるまで少し待つ（反映遅延対策） ---
        waitUntilNotGoingHome(6000);

        // ホバ停止
        sendVS(0f, 0f, 0f, 0f);
        Thread.sleep(RECT_SETTLE_MS);
    }

    private boolean cancelGoHomeBlocking(long waitMs) throws InterruptedException {
        final Object lock = new Object();
        final boolean[] ok = {false};

        flightController.cancelGoHome(err -> {
            if (err != null) {
                Log.e(TAG, "cancelGoHome error: " + err.getDescription());
                ok[0] = false;
            } else {
                Log.i(TAG, "cancelGoHome OK");
                ok[0] = true;
            }
            synchronized (lock) { lock.notifyAll(); }
        });

        synchronized (lock) { lock.wait(waitMs); }
        return ok[0];
    }

    private void waitUntilNotGoingHome(long timeoutMs) throws InterruptedException {
        long t0 = SystemClock.elapsedRealtime();
        while (isRectSpiralRunning && (SystemClock.elapsedRealtime() - t0) < timeoutMs) {
            FlightControllerState st = flightController.getState();
            if (st != null) {
                // 一部機種/SDKでは flightMode や goHomeState の反映が遅れる
                // NOT_EXECUTING でも “going home” の拒否が出ることがあるので、時間待ちが効く
                dji.common.flightcontroller.GoHomeExecutionState gh = st.getGoHomeExecutionState();
                if (gh == dji.common.flightcontroller.GoHomeExecutionState.NOT_EXECUTING) {
                }
            }
            Thread.sleep(200);
        }
    }



    //速度のみの指定となっているが繰り返し呼び出すことやタイミングを考慮すれば時間的な制御可能
    public void moveVxVyYawrateVz(float forward, float right, float yawRate, float up) {//上昇速度設定可能 単位はm/s
        sendMovementCommand(new FlightControlData(right, forward, yawRate, up));
    }

    public boolean moveVxVyYawrateHeight(float forward, float right, float yawRate, float height) {//上昇高度の設定可能
        return sendMovementCommand(new FlightControlData(right, forward, yawRate, height));
    }



//ジンバルの設定//////
    public Gimbal fetchGimbal() {
        BaseProduct product = DJISDKManager.getInstance().getProduct();
        if (product == null) {
            return null;
        }

        return product.getGimbal();
    }

    public boolean setGimbalPitchDegree(float pitchAngleDegree) {//ジンバル角度の設定
        Gimbal gimbal = fetchGimbal();
        if (gimbal == null) {
            Log.e("DroneHelper", "setGimbalPitchDegree failed: Can't fetch gimbal");
            return true;
        }
        Rotation rotation = new Rotation.Builder().pitch(pitchAngleDegree)
                .mode(RotationMode.ABSOLUTE_ANGLE)
                .build();
        gimbal.rotate(rotation, new CommonCallbacks.CompletionCallback() {
            @Override
            public void onResult(DJIError djiError) {
                if (djiError != null) {
                    Log.e("DroneHelper", "setGimbalPitchDegree failed: " + djiError.getDescription());
                }
            }
        });
        return false;
    }

    public void toggleGimbal() {//ジンバルが前向いてたら下に、下向いてたら前を向かせる
        if (gimbalAction == GIMBAL_FORWARD) {
            if (setGimbalPitchDegree(0.0f)) {
                Log.e("DroneHelper", "Gimbal Action failed");
            }
            gimbalAction = GIMBAL_DOWN;
        } else {
            if (setGimbalPitchDegree(-65.0f)) {
                Log.e("DroneHelper", "Gimbal Action failed");
            }
            gimbalAction = GIMBAL_FORWARD;
        }
    }

}
