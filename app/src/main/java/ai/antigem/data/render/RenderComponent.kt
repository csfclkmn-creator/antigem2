package ai.antigem.data.render

import ai.antigem.i18n.L

/**
 * The parts of chat rendering that can be turned on: chemistry `\ce{}` (native, always available) and the blocks
 * that need the downloaded bundle. [version] is exactly what the bundle carries (told to the model as is).
 */
enum class RenderComponent(
    val id: String,
    private val titleText: () -> String,
    private val summaryText: () -> String,
    val library: String,
    val version: String,
    val fromBundle: Boolean
) {
    CHEM("chem", { L.render.bundle.chemicalEquations }, { L.render.bundle.ceReactionsAndFormulasInsideDrawn }, "mhchem syntax", "built in", false),
    SMILES("smiles", { L.render.bundle.moleculeStructures }, { L.render.bundle.smilesBlocks2dStructuresFromSmiles }, "SmilesDrawer", "2.4.1", true),
    FUNCTION_PLOT("functionplot", { L.render.bundle.functionPlots }, { L.render.bundle.functionplotBlocksGraphsDerivatives }, "function-plot", "1.26.0", true),
    JSXGRAPH("jsxgraph", { L.render.bundle.interactiveGeometry }, { L.render.bundle.jsxgraphBlocksDraggableGeometryLoci }, "JSXGraph", "1.14.3", true),
    MATTER("matter", { L.render.bundle.physicsSimulations }, { L.render.bundle.matterBlocks2dRigidBodySimulations }, "Matter.js", "0.20.0", true),
    TIKZ("tikz", { L.render.bundle.tikzCircuitsFigures }, { L.render.bundle.tikzBlocksTikzCircuitikzPgfplotsChemfig }, "TikZJax", "1.0.0-beta24", true),
    MERMAID("mermaid", { L.render.bundle.offlineMermaid }, { L.render.bundle.mermaidDiagramsUseTheBundledCopy }, "Mermaid", "10.9.8", true);
    val title: String get() = titleText()
    val summary: String get() = summaryText()
}
