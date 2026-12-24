package ai.antigem.ui.components

import ai.antigem.data.render.RenderComponent

/** The STEM blocks a fenced code block can be (by its language), each drawn from the downloaded bundle on Android or shown as labeled source on desktop. */
enum class StemKind(val component: RenderComponent, val label: String, val lang: String, val interactive: Boolean) {
    SMILES(RenderComponent.SMILES, "MOLECULE", "smiles", false),
    FUNCTION_PLOT(RenderComponent.FUNCTION_PLOT, "FUNCTION PLOT", "functionplot", true),
    JSXGRAPH(RenderComponent.JSXGRAPH, "GEOMETRY", "jsxgraph", true),
    MATTER(RenderComponent.MATTER, "SIMULATION", "matter", true),
    TIKZ(RenderComponent.TIKZ, "TIKZ", "tikz", false);

    companion object {
        fun fromLang(lang: String): StemKind? = when (lang.trim().lowercase()) {
            "smiles" -> SMILES
            "functionplot", "function-plot", "function_plot" -> FUNCTION_PLOT
            "jsxgraph" -> JSXGRAPH
            "matter", "matterjs", "matter-js", "matter.js" -> MATTER
            "tikz", "circuitikz", "tikzpicture" -> TIKZ
            else -> null
        }
    }
}
