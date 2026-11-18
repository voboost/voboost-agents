/*
 * keys free09-cn-603 slice: com.qinggan.system.QGKeyEvent extracted
 * VERBATIM from the same firmware corpus as the KeyManagerService chain
 * lock (IflytekMotorMaster_release-37a7a45fce79-free-09-chinese-
 * 20260106-6.0.3, the classes2.dex vendor copy of the OEM key event
 * type TranslatorSink constructs for every mapped action;
 * KEYCODE_SWC_USER_DEFINE=3090 and KEYCODE_SRC=65 are the exact pair the
 * steering chain asserts). No behavioral boundary adapters: the class is
 * plain framework code (Parcelable + android.view.KeyEvent subclass)
 * and compiles as-is on the Robolectric android-all host. The corpus
 * self-import (importing its own FQCN) is dropped per fixture
 * convention, and the reflection import is restored for the corpus
 * getKeyCodeByName body.
 */
package com.qinggan.system;

import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import android.view.KeyEvent;

import java.lang.reflect.Field;

public class QGKeyEvent extends KeyEvent {
    public static final Parcelable.Creator<QGKeyEvent> CREATOR = new Parcelable.Creator<QGKeyEvent>() { // from class: com.qinggan.system.QGKeyEvent.1
        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public QGKeyEvent createFromParcel(Parcel parcel) {
            return QGKeyEvent.createFromParcelBody(parcel);
        }

        /* JADX WARN: Can't rename method to resolve collision */
        @Override // android.os.Parcelable.Creator
        public QGKeyEvent[] newArray(int i) {
            return new QGKeyEvent[i];
        }
    };
    public static final int KEYACTION_DOUBLE = 131072;
    public static final int KEYACTION_DOWN = 4096;
    public static final int KEYACTION_HOLD = 16384;
    public static final int KEYACTION_HOLD_STOP = 262144;
    public static final int KEYACTION_LONG = 32768;
    public static final int KEYACTION_LONG_STOP = 524288;
    public static final int KEYACTION_NONE = 0;
    public static final int KEYACTION_SHORT = 8192;
    public static final int KEYACTION_UP = 65536;
    public static final int KEYCODE_AUDIO = 132;
    public static final int KEYCODE_BACK = 33;
    public static final int KEYCODE_BACKLIGHT_DOWN = 193;
    public static final int KEYCODE_BACKLIGHT_UP = 192;
    public static final int KEYCODE_CCP_BACK = 3075;
    public static final int KEYCODE_CCP_CAPTURE = 212;
    public static final int KEYCODE_CCP_DOWN = 195;
    public static final int KEYCODE_CCP_DOWN_LEFT = 207;
    public static final int KEYCODE_CCP_DOWN_RIGHT = 208;
    public static final int KEYCODE_CCP_KNOB_LEFT = 200;
    public static final int KEYCODE_CCP_KNOB_RIGHT = 199;
    public static final int KEYCODE_CCP_LEFT = 196;
    public static final int KEYCODE_CCP_MEDIA = 213;
    public static final int KEYCODE_CCP_MENU = 3074;
    public static final int KEYCODE_CCP_MUTE_OFF = 3076;
    public static final int KEYCODE_CCP_NAVIGAITION = 3073;
    public static final int KEYCODE_CCP_OPERATE_OK = 198;
    public static final int KEYCODE_CCP_PHONE = 209;
    public static final int KEYCODE_CCP_RADIO = 3077;
    public static final int KEYCODE_CCP_RIGHT = 197;
    public static final int KEYCODE_CCP_UP = 194;
    public static final int KEYCODE_CCP_UP_LEFT = 205;
    public static final int KEYCODE_CCP_UP_RIGHT = 206;
    public static final int KEYCODE_CCP_VOLUME_ADD = 3079;
    public static final int KEYCODE_CCP_VOLUME_DEC = 3078;
    public static final int KEYCODE_CUSTOM = 2457;
    public static final int KEYCODE_DOUBLE_CLICK = 3108;
    public static final int KEYCODE_DOUBLE_DOUBLECLICK = 3109;
    public static final int KEYCODE_DOUBLE_DRAG_ANTICLOCKWISE = 3111;
    public static final int KEYCODE_DOUBLE_DRAG_CLOCKWISE = 3110;
    public static final int KEYCODE_DOUBLE_DRAG_DOWN = 3105;
    public static final int KEYCODE_DOUBLE_DRAG_LEFT = 3102;
    public static final int KEYCODE_DOUBLE_DRAG_RIGHT = 3103;
    public static final int KEYCODE_DOUBLE_DRAG_UP = 3104;
    public static final int KEYCODE_DOUBLE_EDGE_LEFT = 3112;
    public static final int KEYCODE_DOUBLE_EDGE_RIGHT = 3113;
    public static final int KEYCODE_DOUBLE_ZOOM_IN = 3107;
    public static final int KEYCODE_DOUBLE_ZOOM_OUT = 3106;
    public static final int KEYCODE_DOWN = 181;
    public static final int KEYCODE_GESTURE_CONFIRM = 250;
    public static final int KEYCODE_GESTURE_ENTER_ALLAPP = 261;
    public static final int KEYCODE_GESTURE_ENTER_HIBOARD = 260;
    public static final int KEYCODE_GESTURE_EXIT_ALLAPP = 255;
    public static final int KEYCODE_GESTURE_EXIT_HIBOARD = 254;
    public static final int KEYCODE_GESTURE_FOCUS_LAST_LAYER = 242;
    public static final int KEYCODE_GESTURE_FOCUS_LEFT_LAYER = 244;
    public static final int KEYCODE_GESTURE_FOCUS_NEXT_LAYER = 243;
    public static final int KEYCODE_GESTURE_FOCUS_RIGHT_LAYER = 245;
    public static final int KEYCODE_GESTURE_MOVE = 253;
    public static final int KEYCODE_GESTURE_PREVIEW_DOWN = 247;
    public static final int KEYCODE_GESTURE_PREVIEW_LEFT = 249;
    public static final int KEYCODE_GESTURE_PREVIEW_RIGHT = 248;
    public static final int KEYCODE_GESTURE_PREVIEW_UP = 246;
    public static final int KEYCODE_GESTURE_ZOOMIN = 251;
    public static final int KEYCODE_GESTURE_ZOOMOUT = 252;
    public static final int KEYCODE_GROUP_SPEAK = 3121;
    public static final int KEYCODE_HANGUP = 176;
    public static final int KEYCODE_HOME = 32;
    public static final int KEYCODE_ICALL = 134;
    public static final int KEYCODE_IVOKA = 130;
    public static final int KEYCODE_IVOKA_MEDIA_NEXT = 201;
    public static final int KEYCODE_IVOKA_MEDIA_PAUSE = 204;
    public static final int KEYCODE_IVOKA_MEDIA_PLAY = 203;
    public static final int KEYCODE_IVOKA_MEDIA_PREVIOUS = 202;
    public static final int KEYCODE_LEFT = 182;
    public static final int KEYCODE_LINK = 131;
    public static final int KEYCODE_LONG_OPERATE_OK = 257;
    public static final int KEYCODE_MAGIC_MODE = 140;
    public static final int KEYCODE_MEDIA = 139;
    public static final int KEYCODE_MEDIA_CLOSE = 10;
    public static final int KEYCODE_MEDIA_EJECT = 11;
    public static final int KEYCODE_MEDIA_FAST_FORWARD = 14;
    public static final int KEYCODE_MEDIA_NEXT = 3;
    public static final int KEYCODE_MEDIA_PAUSE = 9;
    public static final int KEYCODE_MEDIA_PLAY = 8;
    public static final int KEYCODE_MEDIA_PLAY_PAUSE = 6;
    public static final int KEYCODE_MEDIA_PREVIOUS = 4;
    public static final int KEYCODE_MEDIA_RECORD = 12;
    public static final int KEYCODE_MEDIA_REWIND = 13;
    public static final int KEYCODE_MEDIA_STOP = 7;
    public static final int KEYCODE_MEMDOWN = 178;
    public static final int KEYCODE_MEMUP = 177;
    public static final int KEYCODE_MENU = 138;
    public static final int KEYCODE_MODE = 64;
    public static final int KEYCODE_MUTE = 5;
    public static final int KEYCODE_NAVI = 135;
    public static final int KEYCODE_OPERATE_OK = 256;
    public static final int KEYCODE_PHONE = 128;
    public static final int KEYCODE_PHOTOGRAPH = 142;
    public static final int KEYCODE_PICKUP = 179;
    public static final int KEYCODE_POWER = 34;
    public static final int KEYCODE_RADIO = 136;
    public static final int KEYCODE_RADIO_FREQUENCY_DOWN = 187;
    public static final int KEYCODE_RADIO_FREQUENCY_UP = 186;
    public static final int KEYCODE_RADIO_NEXT_STATION = 188;
    public static final int KEYCODE_RIGHT = 183;
    public static final int KEYCODE_SCREEN_MUTE = 3116;
    public static final int KEYCODE_SCREEN_POWER = 3114;
    public static final int KEYCODE_SCREEN_SHORTCUT_APP = 3117;
    public static final int KEYCODE_SCREEN_SWITCH = 3115;
    public static final int KEYCODE_SETUP = 133;
    public static final int KEYCODE_SINGLE_CLICK = 3100;
    public static final int KEYCODE_SINGLE_DOUBLECLICK = 3101;
    public static final int KEYCODE_SINGLE_DRAG_ANTICLOCKWISE = 3093;
    public static final int KEYCODE_SINGLE_DRAG_CLOCKWISE = 3092;
    public static final int KEYCODE_SINGLE_DRAG_DOWN = 3099;
    public static final int KEYCODE_SINGLE_DRAG_LEFT = 3096;
    public static final int KEYCODE_SINGLE_DRAG_RIGHT = 3097;
    public static final int KEYCODE_SINGLE_DRAG_UP = 3098;
    public static final int KEYCODE_SINGLE_EDGE_LEFT = 3094;
    public static final int KEYCODE_SINGLE_EDGE_RIGHT = 3095;
    public static final int KEYCODE_SRC = 65;
    public static final int KEYCODE_START_MONITOR = 3120;
    public static final int KEYCODE_START_RECORD = 3119;
    public static final int KEYCODE_SWC_DOWN = 3083;
    public static final int KEYCODE_SWC_DOWN_WHEEL = 3087;
    public static final int KEYCODE_SWC_ENTER = 3080;
    public static final int KEYCODE_SWC_ESC = 259;
    public static final int KEYCODE_SWC_LEFT = 3084;
    public static final int KEYCODE_SWC_LEFT_WHEEL = 3089;
    public static final int KEYCODE_SWC_RETURN = 3081;
    public static final int KEYCODE_SWC_RIGHT = 3085;
    public static final int KEYCODE_SWC_RIGHT_WHEEL = 3088;
    public static final int KEYCODE_SWC_SEL = 257;
    public static final int KEYCODE_SWC_STANDBY = 3091;
    public static final int KEYCODE_SWC_UP = 3082;
    public static final int KEYCODE_SWC_UP_WHEEL = 3086;
    public static final int KEYCODE_SWC_USER_DEFINE = 3090;
    public static final int KEYCODE_SWITCH_DASHBOARD_STYLE = 3118;
    public static final int KEYCODE_TEL = 129;
    public static final int KEYCODE_TRANSP_MODE = 241;
    public static final int KEYCODE_TURN_LEFT = 184;
    public static final int KEYCODE_TURN_RIGHT = 185;
    public static final int KEYCODE_UNKNOWN = 0;
    public static final int KEYCODE_UP = 180;
    public static final int KEYCODE_VEHICLE = 141;
    public static final int KEYCODE_VIDEO = 137;
    public static final int KEYCODE_VOLUME_DOWN = 1;
    public static final int KEYCODE_VOLUME_UP = 2;
    public static final int KEYCODE_WECHAT = 3122;
    Bundle data;

    public static boolean isDirectionKey(int i) {
        switch (i) {
            case 194:
            case 195:
            case 196:
            case 197:
                return true;
            default:
                return false;
        }
    }

    public static boolean isPhoneKey(int i) {
        return i == 128 || i == 129 || i == 176 || i == 179;
    }

    public static boolean isQGMediaKey(int i) {
        if (i == 3 || i == 4 || i == 13 || i == 14) {
            return true;
        }
        switch (i) {
            case 6:
            case 7:
            case 8:
            case 9:
                return true;
            default:
                switch (i) {
                    case 201:
                    case 202:
                    case 203:
                    case 204:
                        return true;
                    default:
                        return false;
                }
        }
    }

    public static String keyActionToStr(int i) {
        return i != 0 ? i != 4096 ? i != 8192 ? i != 16384 ? i != 32768 ? i != 65536 ? i != 131072 ? i != 262144 ? i != 524288 ? "ACTION_UNKNOWN" : "ACTION_LONG_STOP" : "ACTION_HOLD_STOP" : "ACTION_DOUBLE" : "ACTION_UP" : "ACTION_LONG" : "ACTION_HOLD" : "ACTION_SHORT" : "ACTION_DOWN" : "ACTION_NONE";
    }

    public boolean validateAction(int i) {
        return i == 4096 || i == 8192 || i == 16384 || i == 32768 || i == 65536 || i == 262144 || i == 524288;
    }

    public static String keyCodeToStr(int i) {
        for (Field field : QGKeyEvent.class.getDeclaredFields()) {
            try {
                if (field.getName().startsWith("KEYCODE_") && field.getInt(QGKeyEvent.class) == i) {
                    return field.getName();
                }
            } catch (IllegalAccessException unused) {
                return "None_" + i;
            }
        }
        return "None_" + i;
    }

    public static int getKeyCodeByName(String str) {
        try {
            Field declaredField = QGKeyEvent.class.getDeclaredField(str);
            declaredField.setAccessible(true);
            return ((Integer) declaredField.get(QGKeyEvent.class)).intValue();
        } catch (IllegalAccessException e) {
            e.printStackTrace();
            return 0;
        } catch (NoSuchFieldException e2) {
            e2.printStackTrace();
            return 0;
        }
    }

    public QGKeyEvent(int i, int i2) {
        super(i2, i);
        if (!validateAction(i2)) {
            throw new IllegalArgumentException(String.format("Action %d is not valid action code!", Integer.valueOf(i2)));
        }
    }

    public void setData(Bundle bundle) {
        this.data = bundle;
    }

    public Bundle getData() {
        return this.data;
    }

    @Override // android.view.KeyEvent
    public String toString() {
        Object[] objArr = new Object[3];
        objArr[0] = keyCodeToStr(getKeyCode());
        objArr[1] = keyActionToStr(getAction());
        Bundle bundle = this.data;
        objArr[2] = bundle == null ? "" : bundle.toString();
        return String.format("Code:%s-Action:%s-Data:", objArr);
    }

    public static QGKeyEvent createFromParcelBody(Parcel parcel) {
        return new QGKeyEvent(parcel.readInt(), parcel.readInt(), parcel.readBundle());
    }

    private QGKeyEvent(int i, int i2, Bundle bundle) {
        super(i2, i);
        this.data = bundle;
    }

    @Override // android.view.KeyEvent, android.os.Parcelable
    public void writeToParcel(Parcel parcel, int i) {
        parcel.writeInt(getKeyCode());
        parcel.writeInt(getAction());
        parcel.writeBundle(this.data);
    }
}
