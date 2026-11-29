package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.BlogDatabase
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.bodyOf

@Api
fun sitemap(ctx: ApiContext) {
    val posts = runCatching { BlogDatabase.listPosts(includeDrafts = false) }.getOrDefault(emptyList())
    val xml = buildString {
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">""")
        appendLine("""  <url><loc>https://martinrevert.com.ar/</loc><changefreq>weekly</changefreq><priority>1.0</priority></url>""")
        appendLine("""  <url><loc>https://martinrevert.com.ar/blog</loc><changefreq>daily</changefreq><priority>0.9</priority></url>""")
        for (p in posts) {
            val lastMod = p.updatedAt.take(10).ifBlank { "2026-11-28" }
            appendLine("""  <url><loc>https://martinrevert.com.ar/blog/post?slug=${p.slug}</loc><lastmod>$lastMod</lastmod><changefreq>monthly</changefreq><priority>0.8</priority></url>""")
        }
        appendLine("""</urlset>""")
    }
    ctx.res.body = bodyOf(xml, "application/xml; charset=utf-8")
}
