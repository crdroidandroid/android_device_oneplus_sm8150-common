/*
 * Copyright (C) 2019 The LineageOS Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.camerahelper;

import android.annotation.NonNull;
import android.app.Service;
import android.content.Intent;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;

public class CameraMotorService extends Service implements Handler.Callback {
    private static final boolean DEBUG = true;
    private static final String TAG = "CameraMotorService";

    public static final int CAMERA_EVENT_DELAY_TIME = 100; // ms
    // A full movement takes a bit over 600 ms
    private static final int MOTOR_MOVE_TIME = 800; // ms

    public static final String FRONT_CAMERA_ID = "1";

    public static final int MSG_CAMERA_CLOSED = 1000;
    public static final int MSG_CAMERA_OPEN = 1001;

    private Handler mHandler = new Handler(this);

    private long mMoveEndTime;

    private CameraManager.AvailabilityCallback mAvailabilityCallback =
            new CameraManager.AvailabilityCallback() {
                @Override
                public void onCameraAvailable(@NonNull String cameraId) {
                    super.onCameraAvailable(cameraId);

                    if (cameraId.equals(FRONT_CAMERA_ID)) {
                        scheduleMotorMessage(MSG_CAMERA_CLOSED);
                    }
                }

                @Override
                public void onCameraUnavailable(@NonNull String cameraId) {
                    super.onCameraUnavailable(cameraId);

                    if (cameraId.equals(FRONT_CAMERA_ID)) {
                        scheduleMotorMessage(MSG_CAMERA_OPEN);
                    }
                }
            };

    private void scheduleMotorMessage(int what) {
        // Only the latest camera state matters
        mHandler.removeMessages(MSG_CAMERA_CLOSED);
        mHandler.removeMessages(MSG_CAMERA_OPEN);
        mHandler.sendEmptyMessageDelayed(what, CAMERA_EVENT_DELAY_TIME);
    }

    @Override
    public void onCreate() {
        CameraManager cameraManager = getSystemService(CameraManager.class);
        cameraManager.registerAvailabilityCallback(mAvailabilityCallback, null);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (DEBUG) Log.d(TAG, "Starting service");
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        if (DEBUG) Log.d(TAG, "Destroying service");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public boolean handleMessage(Message msg) {
        // The motor driver drops commands while the motor is moving, so wait for it to finish
        long wait = mMoveEndTime - SystemClock.elapsedRealtime();
        if (wait > 0) {
            mHandler.sendEmptyMessageDelayed(msg.what, wait);
            return true;
        }
        mMoveEndTime = SystemClock.elapsedRealtime() + MOTOR_MOVE_TIME;

        switch (msg.what) {
            case MSG_CAMERA_CLOSED:
                CameraMotorController.setMotorDirection(CameraMotorController.DIRECTION_DOWN);
                CameraMotorController.setMotorEnabled();
                break;
            case MSG_CAMERA_OPEN:
                CameraMotorController.setMotorDirection(CameraMotorController.DIRECTION_UP);
                CameraMotorController.setMotorEnabled();
                break;
        }
        return true;
    }
}
