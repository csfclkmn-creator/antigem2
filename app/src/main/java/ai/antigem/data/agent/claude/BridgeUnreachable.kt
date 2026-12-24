package ai.antigem.data.agent.claude

/** Nothing answered at the bridge address (not running yet, stopped, or unreachable). */
fun Throwable.isBridgeUnreachable(): Boolean =
    this is java.net.ConnectException || this is java.net.NoRouteToHostException || this is java.net.UnknownHostException ||
        // OkHttp reports a connect timeout as SocketTimeoutException("failed to connect …")
        (this is java.net.SocketTimeoutException && message.orEmpty().contains("connect", ignoreCase = true))
