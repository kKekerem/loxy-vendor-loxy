#
# Loxy OS - apps that are added only once their sources exist, so an unfinished
# app can never break the product configuration (emulator target).
#
ifneq ($(wildcard vendor/loxy/packages/LoxyShortcuts/AndroidManifest.xml),)
PRODUCT_PACKAGES += LoxyShortcuts
endif
