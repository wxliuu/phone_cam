LOCAL_PATH := $(call my-dir)
PC_ROOT := $(LOCAL_PATH)

include $(CLEAR_VARS)
LOCAL_MODULE := usb1.0
LOCAL_SRC_FILES := prebuilt/$(TARGET_ARCH_ABI)/libusb1.0.so
LOCAL_EXPORT_C_INCLUDES := $(PC_ROOT)/libusb $(PC_ROOT)/libusb/libusb
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := jpeg-turbo212
LOCAL_SRC_FILES := prebuilt/$(TARGET_ARCH_ABI)/libjpeg-turbo212.so
LOCAL_EXPORT_C_INCLUDES := $(PC_ROOT)/libjpeg-turbo $(PC_ROOT)/libjpeg-turbo/include
include $(PREBUILT_SHARED_LIBRARY)

include $(CLEAR_VARS)
LOCAL_MODULE := yuv
LOCAL_SRC_FILES := prebuilt/$(TARGET_ARCH_ABI)/libyuv.so
LOCAL_EXPORT_C_INCLUDES := $(PC_ROOT)/libyuv/include
include $(PREBUILT_SHARED_LIBRARY)

include $(PC_ROOT)/libuvc/android/jni/Android.mk
include $(PC_ROOT)/UVCCamera/Android.mk
