package ar.com.martinrevert.web.api

import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.*

@Api
fun hello(ctx: ApiContext) {
    ctx.res.body = Body.json("""{"message":"Hola Mundo desde Kobweb JVM!"}""")
}
