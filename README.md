# vendor/loxy

Loxy OS customization layer for AOSP 17 (`android-17.0.0_r1`).
Hooked into the product via `build/make/target/product/aosp_x86_64.mk`
(`$(call inherit-product-if-exists, vendor/loxy/config/loxy_x86_64.mk)`).

Layout:
- `config/`   product makefiles (packages, copy files, properties)
- `lib/`      LoxyCommon static library (settings keys, materials, squircle, springs, solar math)
- `packages/` Loxy system apps (LoxyServices, LoxyClocks, LoxyWidgets, LoxyWallpapers)
- `overlay/`  runtime resource overlays (compact dimens, Extra Dark, fonts, icon shapes)
- `prebuilt/` bootanimation / shutdownanimation / fonts / media
- `sepolicy/` SELinux policy additions

Build: `source build/envsetup.sh && lunch aosp_x86_64-trunk_staging-userdebug && m -j16`
