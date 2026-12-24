package ai.antigem.domain.chat

import ai.antigem.data.media.DesktopInlineMediaCache
import ai.antigem.domain.model.ChatAttachment

/** Construct on the session worker. Never reuse an engine when switching account or agent. */
class TrajectoryEngine(
    cache: DesktopInlineMediaCache,
    private val modelForName: (String) -> String?,
    private val sizeLabel: (Long) -> String,
    private val files: (String, String) -> List<ChatAttachment>,
    toolPreviews: Boolean = false,
) : TrajectoryProcessor(toolPreviews, cache) {
    val parser = JsonTrajectoryParser(cache) { operation, error ->
        System.err.println("$operation failed (${error.javaClass.simpleName})")
    }

    override fun resolveCloudModel(name: String) = modelForName(name)
    override fun formatSize(bytes: Long) = sizeLabel(bytes)
    override fun attachedFiles(text: String, idPrefix: String) = files(text, idPrefix)
}
