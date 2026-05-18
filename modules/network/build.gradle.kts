// Trove SPEC §3.1 / §4.1 / §5.6: loader-neutral network module (TR-003).
// References Mojang's networking types (net.minecraft.network.codec.PacketCodec,
// net.minecraft.network.RegistryFriendlyByteBuf, etc.) — uniform across all
// three loaders in MC 26.1+, so this module publishes a single JAR
// (me.roundaround:trove-network:V+MC) without a loader axis. Allay's
// GameArtifactConfigurator + PatchGameJarConfigurator put the Mojang client
// JAR on compileOnly so the codec types resolve.

plugins {
    id("me.roundaround.allay")
}

allay {
    configureForLoaderNeutralLibrary()
}
