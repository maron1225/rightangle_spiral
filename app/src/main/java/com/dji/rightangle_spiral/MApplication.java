package com.dji.rightangle_spiral;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.RequiresApi;

import dji.sdk.base.BaseProduct;
import dji.sdk.sdkmanager.DJISDKManager;

public class MApplication extends Application {
    private DApplication demoApplication;
    private static BaseProduct mProduct;

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);

        com.cySdkyc.clx.Helper.install(this); // ← いったんコメントアウトして切り分け

        if (demoApplication == null) {
            demoApplication = new DApplication();
            demoApplication.setContext(this);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            demoApplication.onCreate();
        }
    }

    public static synchronized BaseProduct getProductInstance() {
        if (null == mProduct) {
            mProduct = DJISDKManager.getInstance().getProduct();
            if (mProduct == null) {
                Log.e("MApplication", "Product instance is null");
            } else {
                Log.i("MApplication", "Product instance obtained: " + mProduct.getModel().getDisplayName());
            }
        }
        return mProduct;
    }

    public static class DApplication extends Application {
        public static final String FLAG_CONNECTION_CHANGE = "activationDemo_connection_change";
        public Handler mHandler;
        private Application instance;
        private static BaseProduct mProduct;

        public void setContext(Application application) {
            instance = application;
        }

        @Override
        public Context getApplicationContext() {
            return instance;
        }

        @RequiresApi(api = Build.VERSION_CODES.R)
        @Override
        public void onCreate() {
            super.onCreate();
            mHandler = new Handler(Looper.getMainLooper());
        }

        public static synchronized BaseProduct getProductInstance() {
            if (null == mProduct) {
                mProduct = DJISDKManager.getInstance().getProduct();
                if (mProduct == null) {
                    Log.e("DApplication", "Product instance is null");
                } else {
                    Log.i("DApplication", "Product instance obtained: " + mProduct.getModel().getDisplayName());
                }
            }
            return mProduct;
        }

        private void notifyStatusChange() {
            mHandler.removeCallbacks(updateRunnable);
            mHandler.postDelayed(updateRunnable, 500);
        }

        private final Runnable updateRunnable = new Runnable() {
            @Override
            public void run() {
                Intent intent = new Intent(FLAG_CONNECTION_CHANGE);
                getApplicationContext().sendBroadcast(intent);
            }
        };
    }

}

