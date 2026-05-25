package me.roundaround.trove.resource;

// Loader-neutral pack activation policy. Per-loader bridges map this onto
// each loader's own pack-discovery API:
//   - Fabric:   net.fabricmc.fabric.api.resource.v1.pack.PackActivationType
//   - NeoForge: AddPackFindersEvent + PackSelectionConfig.alwaysActive flag
//   - Forge:    AddPackFindersEvent + PackSelectionConfig.alwaysActive flag
//
// NORMAL matches RoundaLib's historical default (the same one BuiltinResourcePack.register's
// 3-arg overload picked). DEFAULT_ENABLED is the rarer "selected on first load,
// user can disable" case; ALWAYS_ENABLED is the always-on / non-selectable case
// (rare; mostly for built-in shaders or core overrides).
public enum PackActivation {
    NORMAL,
    DEFAULT_ENABLED,
    ALWAYS_ENABLED
}
