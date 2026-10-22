#
# Loxy OS on x86_64.
# Emulator (main target):  lunch sdk_phone64_x86_64-trunk_staging-userdebug
#   hooked from device/generic/goldfish/64bitonly/product/sdk_phone64_x86_64.mk
# GSI (system image only): lunch aosp_x86_64-trunk_staging-userdebug
#   hooked from build/make/target/product/aosp_x86_64.mk; that target uses a
#   Soong-defined system image, so nothing Loxy adds may go to /system and every
#   module must also be listed in loxy_system_image_defaults (vendor/loxy/Android.bp).
#

$(call inherit-product, vendor/loxy/config/common.mk)

# Google apps (MindTheGapps, real copy at vendor/gapps)
$(call inherit-product-if-exists, vendor/gapps/x86_64/x86_64-vendor.mk)

# Optional Loxy apps (only when their sources exist)
$(call inherit-product-if-exists, vendor/loxy/config/loxy_optional.mk)
