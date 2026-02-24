package com.airscreen.receiver

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import expo.modules.kotlin.AppContext
import expo.modules.kotlin.views.ExpoView

class AirPlayReceiverView(
  context: Context,
  appContext: AppContext
) : ExpoView(context, appContext), SurfaceHolder.Callback {
  private val surfaceView = SurfaceView(context)
  private var streamWidth: Int = 1920
  private var streamHeight: Int = 1080

  init {
    addView(
      surfaceView,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT
      )
    )
    surfaceView.holder.addCallback(this)
    surfaceView.keepScreenOn = true
  }

  fun setStreamWidth(width: Int) {
    streamWidth = width.coerceAtLeast(16)
    AirPlayReceiverEngine.updateStreamSize(streamWidth, streamHeight)
  }

  fun setStreamHeight(height: Int) {
    streamHeight = height.coerceAtLeast(16)
    AirPlayReceiverEngine.updateStreamSize(streamWidth, streamHeight)
  }

  fun setDropThresholdMs(value: Int) {
    AirPlayReceiverEngine.setDropThresholdMs(value)
  }

  override fun surfaceCreated(holder: SurfaceHolder) {
    AirPlayReceiverEngine.attachSurface(holder.surface, streamWidth, streamHeight)
  }

  override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
    AirPlayReceiverEngine.attachSurface(holder.surface, streamWidth, streamHeight)
  }

  override fun surfaceDestroyed(holder: SurfaceHolder) {
    AirPlayReceiverEngine.detachSurface(holder.surface)
  }
}
