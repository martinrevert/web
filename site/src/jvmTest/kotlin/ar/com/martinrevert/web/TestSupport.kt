package ar.com.martinrevert.web

import ar.com.martinrevert.web.db.BlogDatabase
import com.sun.net.httpserver.HttpServer
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.data.Data
import com.varabyte.kobweb.api.data.MutableData
import com.varabyte.kobweb.api.env.Environment
import com.varabyte.kobweb.api.http.Body
import com.varabyte.kobweb.api.http.Headers
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.MutableHeaders
import com.varabyte.kobweb.api.http.Request
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.log.Logger
import org.h2.jdbcx.JdbcDataSource
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.sql.Connection
import java.sql.SQLException
import java.util.UUID
import javax.sql.DataSource

object TestSupport {

    fun createH2DataSource(): DataSource {
        val dbName = "test_${UUID.randomUUID().toString().replace("-", "")}"
        val ds = JdbcDataSource().apply {
            setURL("jdbc:h2:mem:$dbName;MODE=MariaDB;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1")
            user = "sa"
            password = ""
        }
        BlogDatabase.initSchemaForTest(ds)
        return ds
    }

    fun failingDataSource(): DataSource = object : DataSource {
        override fun getConnection(): Connection = throw SQLException("Simulated DB outage")
        override fun getConnection(username: String?, password: String?): Connection =
            throw SQLException("Simulated DB outage")
        override fun getLogWriter(): PrintWriter? = null
        override fun setLogWriter(out: PrintWriter?) {}
        override fun setLoginTimeout(seconds: Int) {}
        override fun getLoginTimeout(): Int = 0
        override fun getParentLogger(): java.util.logging.Logger = java.util.logging.Logger.getGlobal()
        override fun <T : Any?> unwrap(iface: Class<T>?): T = throw SQLException("Unsupported")
        override fun isWrapperFor(iface: Class<*>?): Boolean = false
    }

    fun apiContext(
        method: HttpMethod = HttpMethod.GET,
        params: Map<String, String> = emptyMap(),
        headers: Map<String, List<String>> = emptyMap(),
        bodyText: String? = null,
        bodyBytes: ByteArray? = null,
        contentType: String = "application/json"
    ): ApiContext {
        val reqBody: Body? = when {
            bodyBytes != null -> bodyOf(bodyBytes, contentType)
            bodyText != null -> bodyOf(bodyText, contentType)
            else -> null
        }
        val details = Request.Connection.Details(
            scheme = "http",
            version = "HTTP/1.1",
            localAddress = "127.0.0.1",
            localHost = "localhost",
            localPort = 8080,
            remoteAddress = "127.0.0.1",
            remoteHost = "localhost",
            remotePort = 50000,
            serverHost = "localhost",
            serverPort = 8080
        )
        val req = object : Request {
            override val connection: Request.Connection = Request.Connection(details, details)
            override val method: HttpMethod = method
            override val params: Map<String, String> = params
            override val queryParams: Map<String, String> = params
            override val headers: Headers = MutableHeaders(headers)
            override val cookies: Map<String, String> = emptyMap()
            override val data: Data = MutableData()
            override val body: Body? = reqBody
        }
        val logger = object : Logger {
            override fun trace(message: String) {}
            override fun debug(message: String) {}
            override fun info(message: String) {}
            override fun warn(message: String) {}
            override fun error(message: String) {}
        }
        return ApiContext(Environment.PROD, req, MutableData(), logger)
    }

    fun startStubServer(
        path: String = "/webhook",
        handler: (String) -> Pair<Int, String>
    ): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext(path) { exchange ->
            val reqBody = exchange.requestBody.bufferedReader().readText()
            val (status, respBody) = handler(reqBody)
            val bytes = respBody.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}$path"
        return server to url
    }
}
