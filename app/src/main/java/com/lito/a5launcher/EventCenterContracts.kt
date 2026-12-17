package com.lito.a5launcher

import android.content.IntentFilter
import android.view.KeyEvent

/**
 * Broadcast actions, extra keys, and key code labels verified against
 * EventCenter (`1.0-2026-11-18:17-47`, `update14_HdBT.zip`).
 */
internal object EventCenterContracts {
    const val ACTION_CAN_KEY_EVT = "com.choiceway.eventcenter.EventUtils.ZXW_CAN_KEY_EVT"
    const val EXTRA_CAN_KEY_CODE = "com.choiceway.eventcenter.EventUtils.ZXW_CAN_KEY_EVT_EXTRA"

    const val ACTION_MMI_FOCUS_MOVE =
        "com.choiceway.eventcenter.EventUtils.ZXW_ORIGINAL_MCU_KEY_FOCUS_MOVE_EVT"
    const val EXTRA_MMI_FOCUS_MOVE =
        "com.choiceway.eventcenter.EventUtils.ZXW_ORIGINAL_MCU_KEY_FOCUS_MOVE_DATA"

    const val ACTION_SEND_MCU_DATA = "ZXW_ACTION_SEND_MCU_DATA_FROM_EVENTCENTER"
    const val EXTRA_MCU_DATA = "data"

    const val ACTION_SEND_AIR_DATA = "ZXW_ACTION_SEND_AIR_DATA"
    const val EXTRA_AIR_DATA = "ZXW_ACTION_SEND_AIR_DATA_KEY"

    const val ACTION_GEAR_TYPE_CHANGE = "ZXW_ACTION_GEAR_TYPE_CHANGE"
    const val EXTRA_GEAR_TYPE = "ZXW_ACTION_GEAR_TYPE_CHANGE_EXTRA"

    const val ACTION_BACKCAR_START = "com.choiceway.eventcenter.EventUtils.MCU_MSG_BACKCAR_START"
    const val ACTION_BACKCAR_END = "com.choiceway.eventcenter.EventUtils.MCU_MSG_BACKCAR_END"

    const val ACTION_ENTER_REVERSE_IMAGE = "com.szchoiceway.action.ENTER_REVERSE_IMAGE"
    const val ACTION_EXIT_REVERSE_IMAGE = "com.szchoiceway.action.EXIT_REVERSE_IMAGE"

    const val ACTION_AUXILIARY_RADAR = "com.szchoiceway.action.AUXILIARY_RADAR"
    const val EXTRA_AUXILIARY_RADAR_STATE = "state"

    const val ACTION_RADAR_INFO = "com.szchoiceway.eventcenter.EventUtils.MCU_CAR_CAN_RADAR_INFO"
    const val EXTRA_RADAR_DATA = "EventUtils.CAR_CAN_DATA"

    const val ACTION_WHEEL_TRACK = "com.choiceway.eventcenter.EventUtils.ZXW_CAN_WHEEL_TRACK_EVT"
    const val EXTRA_WHEEL_TRACK = "com.choiceway.eventcenter.EventUtils.ZXW_CAN_WHEEL_TRACK_EVT_EXTRA"

    const val ACTION_ORIGINAL_START = "com.szchoiceway.eventcenter.KSW_ORIGINAL_START"
    const val ACTION_ORIGINAL_END = "com.szchoiceway.eventcenter.KSW_ORIGINAL_END"

    const val ACTION_BT_STATE = "com.szchoiceway.eventcenter.EventUtils.BT_STATE"
    const val EXTRA_BT_STATE = "bt_state"

    const val ACTION_BT_PHONE_CALL = "ZXW_ACTION_BT_PHONE_CALL_INTERFACE"
    const val EXTRA_BT_PHONE_CALL = "ZXW_ACTION_BT_PHONE_CALL_INTERFACE_EXTRA"

    const val ACTION_AUTO_PARK_STATUS = "ZXW_ACTION_UPDATE_AUTO_PARK_STATUS"
    const val EXTRA_AUTO_PARK_STATUS = "ZXW_ACTION_UPDATE_AUTO_PARK_STATUS_KEY"

    const val ACTION_CAN_VER_CHANGE = "com.szchoiceway.can.ZXW_CAN_VER_CHANGE"

    const val ACTION_DIAGNOSIS_MESSAGE = "ZXW_ACTION_RECEIVE_DIAGNOSIS_MESSAGE"

    const val ACTION_TXZ_VOICE_ALERT = "com.szchoiceway.ACTION_TXZ_VOICE__BROADCAST"
    const val EXTRA_TXZ_VOICE_KEY = "com.szchoiceway.ACTION_TXZ_VOICE__BROADCAST_KEY"
    const val EXTRA_TXZ_VOICE_VALUE = "com.szchoiceway.ACTION_TXZ_VOICE__BROADCAST_VALUE"

    fun createBroadcastFilter(): IntentFilter = IntentFilter().apply {
        addAction(ACTION_CAN_KEY_EVT)
        addAction(ACTION_MMI_FOCUS_MOVE)
        addAction(ACTION_SEND_MCU_DATA)
        addAction(ACTION_SEND_AIR_DATA)
        addAction(ACTION_GEAR_TYPE_CHANGE)
        addAction(ACTION_BACKCAR_START)
        addAction(ACTION_BACKCAR_END)
        addAction(ACTION_ENTER_REVERSE_IMAGE)
        addAction(ACTION_EXIT_REVERSE_IMAGE)
        addAction(ACTION_AUXILIARY_RADAR)
        addAction(ACTION_RADAR_INFO)
        addAction(ACTION_WHEEL_TRACK)
        addAction(ACTION_ORIGINAL_START)
        addAction(ACTION_ORIGINAL_END)
        addAction(ACTION_BT_STATE)
        addAction(ACTION_BT_PHONE_CALL)
        addAction(ACTION_AUTO_PARK_STATUS)
        addAction(ACTION_CAN_VER_CHANGE)
        addAction(ACTION_DIAGNOSIS_MESSAGE)
        addAction(ACTION_TXZ_VOICE_ALERT)
    }

    fun mcuCanKeyName(code: Int): String = when (code) {
        2 -> "NEXT"
        3 -> "PREV"
        6 -> "PLAY_PAUSE"
        9 -> "MENU"
        15 -> "EJECT"
        16 -> "MODE"
        22 -> "HANGUP"
        23 -> "TALK"
        55 -> "NAV"
        56 -> "ANSWER"
        85 -> "RETURN"
        else -> "CODE_$code"
    }

    fun mmiFocusMoveName(code: Int): String = when (code) {
        1 -> "LEFT"
        2 -> "RIGHT"
        3 -> "UP"
        4 -> "DOWN"
        5 -> "ENTER"
        7 -> "KNOB_CCW"
        8 -> "KNOB_CW"
        else -> "MOVE_$code"
    }

    fun isTraceableHardwareKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_MENU,
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_VOICE_ASSIST,
        KeyEvent.KEYCODE_SEARCH,
        KeyEvent.KEYCODE_CALL,
        KeyEvent.KEYCODE_ENDCALL,
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE,
        -> true
        else -> false
    }
}
