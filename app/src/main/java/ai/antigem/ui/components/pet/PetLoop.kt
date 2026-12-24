package ai.antigem.ui.components.pet

/**
 * The single frame loop: fixed 1/60 s sub-steps, then one state write that redraws/re-places the pet.
 * Paces itself to the pet's wanted frame rate and parks with no frames at all while it rests (see the header).
 */
internal suspend fun runPetLoop(sim: PetSim) {
    // pet_play / Try it reach every pet on screen through here
    val remote: (ai.antigem.ui.components.pet.pack.PackRemote.Command) -> Unit = { c -> sim.remote(c.what, c.ms) }
    ai.antigem.ui.components.pet.pack.PackRemote.listen(remote)
    sim.art?.attach(sim)
    try {
        petLoop(sim)
    } finally {
        ai.antigem.ui.components.pet.pack.PackRemote.unlisten(remote)
        sim.art?.detach(sim)
    }
}
