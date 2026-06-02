// Trove loader-neutral datagen helper module. References only
// net.minecraft.data.* / net.minecraft.client.data.* (uniform across all three
// loaders in MC 26.1+) plus the @DataGen marker the consumer applies (which
// lives in Allay's game-free api jar, not here). Bundled per-consumer via
// Allay's libBundle; never loaded at runtime — only by the datagen launcher.

plugins {
  id("me.roundaround.allay")
}

allay {
  loaderNeutralLibraryMode()
}
