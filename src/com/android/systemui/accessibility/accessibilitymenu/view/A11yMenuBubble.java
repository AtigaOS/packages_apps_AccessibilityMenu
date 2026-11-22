/*
 * Copyright (C) 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.systemui.accessibility.accessibilitymenu.view;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;

import androidx.preference.PreferenceManager;

import com.android.systemui.accessibility.accessibilitymenu.AccessibilityMenuService;
import com.android.systemui.accessibility.accessibilitymenu.R;

/**
 * A small, draggable floating bubble that toggles the Accessibility Menu overlay.
 *
 * <p>The bubble is an accessibility overlay window ({@link
 * WindowManager.LayoutParams#TYPE_ACCESSIBILITY_OVERLAY}). Tapping it opens or closes the menu,
 * dragging it moves it around and it snaps to the closest horizontal edge when released. Its
 * position is remembered across sessions.
 */
public class A11yMenuBubble {

    private static final String PREF_BUBBLE_X = "pref_bubble_x";
    private static final String PREF_BUBBLE_Y = "pref_bubble_y";

    private final AccessibilityMenuService mService;
    private final WindowManager mWindowManager;
    private final SharedPreferences mPrefs;
    private final int mTouchSlop;
    private final int mSize;
    private final int mMargin;

    private ImageButton mBubbleView;
    private WindowManager.LayoutParams mLayoutParams;
    private boolean mShown;

    public A11yMenuBubble(AccessibilityMenuService service) {
        mService = service;
        mWindowManager = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        mPrefs = PreferenceManager.getDefaultSharedPreferences(service);
        mTouchSlop = ViewConfiguration.get(service).getScaledTouchSlop();
        mSize = service.getResources().getDimensionPixelSize(R.dimen.a11ymenu_bubble_size);
        mMargin = service.getResources().getDimensionPixelSize(R.dimen.a11ymenu_bubble_margin);
    }

    /** Adds the bubble window to the screen if it is not shown yet. */
    public void show() {
        if (mShown) {
            return;
        }
        mLayoutParams = createLayoutParams();
        mBubbleView = new ImageButton(mService);
        mBubbleView.setImageResource(R.drawable.ic_a11y_bubble);
        mBubbleView.setBackgroundResource(R.drawable.bubble_background);
        mBubbleView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        mBubbleView.setPadding(0, 0, 0, 0);
        mBubbleView.setContentDescription(
                mService.getString(R.string.accessibility_menu_service_name));
        mBubbleView.setOnTouchListener(mOnTouchListener);
        mWindowManager.addView(mBubbleView, mLayoutParams);
        mShown = true;
    }

    /** Removes the bubble window from the screen. */
    public void hide() {
        if (!mShown) {
            return;
        }
        mWindowManager.removeView(mBubbleView);
        mBubbleView.setOnTouchListener(null);
        mBubbleView = null;
        mShown = false;
    }

    /**
     * Re-clamps the bubble into the current screen bounds, e.g. after the display size or the
     * orientation changed.
     */
    public void onConfigurationChanged() {
        if (!mShown) {
            return;
        }
        final Rect bounds = getPositionBounds();
        mLayoutParams.x = clamp(mLayoutParams.x, bounds.left, bounds.right);
        mLayoutParams.y = clamp(mLayoutParams.y, bounds.top, bounds.bottom);
        mWindowManager.updateViewLayout(mBubbleView, mLayoutParams);
    }

    private WindowManager.LayoutParams createLayoutParams() {
        final WindowManager.LayoutParams params = new WindowManager.LayoutParams();
        params.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        params.format = PixelFormat.TRANSLUCENT;
        params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        params.gravity = Gravity.TOP | Gravity.START;
        params.width = mSize;
        params.height = mSize;
        params.setTitle(mService.getString(R.string.accessibility_menu_service_name));

        final Rect bounds = getPositionBounds();
        final DisplayMetrics metrics = getDisplayMetrics();
        final int defaultX = bounds.right;
        final int defaultY = clamp((int) (metrics.heightPixels * 0.6f), bounds.top, bounds.bottom);
        params.x = clamp(mPrefs.getInt(PREF_BUBBLE_X, defaultX), bounds.left, bounds.right);
        params.y = clamp(mPrefs.getInt(PREF_BUBBLE_Y, defaultY), bounds.top, bounds.bottom);
        return params;
    }

    private void moveTo(int x, int y) {
        final Rect bounds = getPositionBounds();
        mLayoutParams.x = clamp(x, bounds.left, bounds.right);
        mLayoutParams.y = clamp(y, bounds.top, bounds.bottom);
        mWindowManager.updateViewLayout(mBubbleView, mLayoutParams);
    }

    private void snapToEdgeAndSave() {
        final Rect bounds = getPositionBounds();
        final DisplayMetrics metrics = getDisplayMetrics();
        final int center = mLayoutParams.x + mSize / 2;
        mLayoutParams.x = center < metrics.widthPixels / 2 ? bounds.left : bounds.right;
        mWindowManager.updateViewLayout(mBubbleView, mLayoutParams);
        mPrefs.edit()
                .putInt(PREF_BUBBLE_X, mLayoutParams.x)
                .putInt(PREF_BUBBLE_Y, mLayoutParams.y)
                .apply();
    }

    /** Allowed bubble positions: keeps the bubble fully on screen with a small margin. */
    private Rect getPositionBounds() {
        final DisplayMetrics metrics = getDisplayMetrics();
        final int maxX = Math.max(mMargin, metrics.widthPixels - mSize - mMargin);
        final int maxY = Math.max(mMargin, metrics.heightPixels - mSize - mMargin);
        return new Rect(mMargin, mMargin, maxX, maxY);
    }

    @SuppressWarnings("deprecation")
    private DisplayMetrics getDisplayMetrics() {
        final DisplayMetrics metrics = new DisplayMetrics();
        mWindowManager.getDefaultDisplay().getMetrics(metrics);
        return metrics;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private final View.OnTouchListener mOnTouchListener = new View.OnTouchListener() {
        private int mStartX;
        private int mStartY;
        private float mTouchStartX;
        private float mTouchStartY;
        private boolean mDragging;

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    mStartX = mLayoutParams.x;
                    mStartY = mLayoutParams.y;
                    mTouchStartX = event.getRawX();
                    mTouchStartY = event.getRawY();
                    mDragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    final float dx = event.getRawX() - mTouchStartX;
                    final float dy = event.getRawY() - mTouchStartY;
                    if (!mDragging && Math.hypot(dx, dy) > mTouchSlop) {
                        mDragging = true;
                    }
                    if (mDragging) {
                        moveTo(mStartX + Math.round(dx), mStartY + Math.round(dy));
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (mDragging) {
                        snapToEdgeAndSave();
                    } else {
                        mService.toggleVisibility();
                    }
                    return true;
                default:
                    return false;
            }
        }
    };
}
