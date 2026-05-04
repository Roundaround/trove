// Root build for Trove (SPEC §3.1). Allay is NOT applied at the root —
// every (module, loader) subproject applies it on its own.

tasks.register("publishAll") {
    group = "publishing"
    description = "Publish every (module, loader) subproject to the Roundaround Maven repository."
    dependsOn(
        subprojects.map { sub ->
            sub.path + ":publishMavenPublicationToRoundaroundMavenRepositoryRepository"
        }
    )
}
