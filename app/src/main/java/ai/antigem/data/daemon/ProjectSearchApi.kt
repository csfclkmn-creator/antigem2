package ai.antigem.data.daemon

import org.json.JSONArray
import org.json.JSONObject

private const val SEARCH_CALL_TIMEOUT_SECONDS = 22L

internal data class ProjectSearchQuery(
    val text: String,
    val include: String,
    val exclude: String,
    val caseSensitive: Boolean,
    val regex: Boolean,
    val wholeWord: Boolean
) {
    fun toJson(root: String) = JSONObject()
        .put("root", root)
        .put("query", text)
        .put("include", pathFilters(include))
        .put("exclude", pathFilters(exclude))
        .put("caseSensitive", caseSensitive)
        .put("regex", regex)
        .put("wholeWord", wholeWord)

    private fun pathFilters(value: String) = JSONArray(value.split(',').map(String::trim).filter(String::isNotEmpty))
}

internal data class ProjectSearchHit(
    val file: String,
    val path: String,
    val line: Int,
    val column: Int,
    val endColumn: Int,
    val text: String,
    val highlightStart: Int,
    val highlightEnd: Int
) {
    val visibleMatch: String get() = text.substring(highlightStart, highlightEnd)
}

internal data class ProjectSearchResults(
    val files: Map<String, List<ProjectSearchHit>>,
    val lineCount: Int,
    val truncated: Boolean
)

internal data class ProjectPreviewLine(val line: Int, val before: String, val after: String)

internal data class ProjectFilePreview(
    val file: String,
    val path: String,
    val hash: String,
    val resultHash: String,
    val lines: List<ProjectPreviewLine>,
    val ranges: JSONArray,
    val issue: String
)

internal class ProjectSearchApi(private val bridgeUrl: String, private val root: String) {
    suspend fun search(query: ProjectSearchQuery): Result<ProjectSearchResults> =
        IdeApiClient.projectSearchRequest(
            bridgeUrl, "/api/search/project", query.toJson(root),
            timeoutSeconds = SEARCH_CALL_TIMEOUT_SECONDS
        ) { response ->
            val hits = response.getJSONArray("lines").objects { row ->
                val highlight = row.getJSONObject("highlight")
                val text = row.getString("text")
                val start = highlight.getInt("start").coerceIn(0, text.length)
                val end = highlight.getInt("end").coerceIn(start, text.length)
                val column = row.getInt("column")
                ProjectSearchHit(
                    file = row.getString("file"),
                    path = row.getString("path"),
                    line = row.getInt("line"),
                    column = column,
                    endColumn = row.optInt("endColumn", column + (end - start)),
                    text = text,
                    highlightStart = start,
                    highlightEnd = end
                )
            }
            ProjectSearchResults(hits.groupBy { it.file }, hits.size, response.optBoolean("truncated"))
        }

    suspend fun preview(query: ProjectSearchQuery, replacement: String): Result<List<ProjectFilePreview>> =
        IdeApiClient.projectSearchRequest(
            bridgeUrl, "/api/search/project", query.toJson(root).put("replacement", replacement),
            timeoutSeconds = SEARCH_CALL_TIMEOUT_SECONDS
        ) { response ->
            response.getJSONArray("files").objects { row ->
                ProjectFilePreview(
                    file = row.getString("file"),
                    path = row.getString("path"),
                    hash = row.optString("hash"),
                    resultHash = row.optString("resultHash"),
                    lines = row.optJSONArray("lines")?.objects { line ->
                        ProjectPreviewLine(line.getInt("line"), line.getString("before"), line.getString("after"))
                    }.orEmpty(),
                    ranges = row.optJSONArray("ranges") ?: JSONArray(),
                    issue = row.optString("issue")
                )
            }
        }

    suspend fun replace(file: ProjectFilePreview, replacement: String): Result<String> =
        IdeApiClient.projectSearchRequest(
            bridgeUrl,
            "/api/search/project/replace",
            JSONObject().put("root", root)
                .put("file", file.file)
                .put("hash", file.hash)
                .put("resultHash", file.resultHash)
                .put("replacement", replacement)
                .put("ranges", file.ranges)
        ) { response -> response.getString("hash") }

    private fun <T> JSONArray.objects(parse: (JSONObject) -> T): List<T> =
        List(length()) { index -> parse(getJSONObject(index)) }
}
