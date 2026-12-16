package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.HomeDatabase
import ar.com.martinrevert.web.i18n.HomeTranslator
import ar.com.martinrevert.web.model.HomeActionRequest
import ar.com.martinrevert.web.model.HomeActionResponse
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val homeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Api
suspend fun home(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> {
                val mode = ctx.req.params["mode"]
                if (mode == "admin") {
                    val state = HomeDatabase.getAdminState()
                    ctx.res.body = bodyOf(homeJson.encodeToString(state), "application/json")
                } else {
                    val lang = ctx.req.params["lang"]
                    val published = HomeDatabase.getPublished(lang)
                    ctx.res.body = bodyOf(homeJson.encodeToString(published), "application/json")
                }
            }

            HttpMethod.PUT -> {
                val rawBody = ctx.req.body?.text() ?: ""
                if (rawBody.isBlank()) {
                    ctx.res.status = 400
                    ctx.res.body = bodyOf(
                        homeJson.encodeToString(HomeActionResponse(false, "Empty body")),
                        "application/json"
                    )
                    return
                }
                val req = homeJson.decodeFromString<HomeActionRequest>(rawBody)
                when (req.action) {
                    "save_draft" -> {
                        val cfg = req.config
                        if (cfg == null) {
                            ctx.res.status = 400
                            ctx.res.body = bodyOf(
                                homeJson.encodeToString(HomeActionResponse(false, "Missing config")),
                                "application/json"
                            )
                            return
                        }
                        val state = HomeDatabase.saveDraft(cfg, req.note)
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Draft saved", state)),
                            "application/json"
                        )
                    }

                    "publish" -> {
                        val currentAdmin = HomeDatabase.getAdminState()
                        val base = req.config ?: currentAdmin.draft
                        val (translated, warnings) = HomeTranslator.translate(base)
                        val merged = currentAdmin.draftTranslations + translated
                        val state = HomeDatabase.publish(base, merged, req.note)
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Published", state, warnings)),
                            "application/json"
                        )
                    }

                    "retranslate" -> {
                        val currentAdmin = HomeDatabase.getAdminState()
                        val base = req.config ?: currentAdmin.draft
                        if (req.config != null) {
                            HomeDatabase.saveDraft(base, req.note)
                        }
                        val (translated, warnings) = HomeTranslator.translate(base)
                        val state = HomeDatabase.saveDraftTranslations(translated)
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Translated", state, warnings)),
                            "application/json"
                        )
                    }

                    "update_translation" -> {
                        val lang = req.lang
                        val cfg = req.config
                        if (lang.isNullOrBlank() || cfg == null) {
                            ctx.res.status = 400
                            ctx.res.body = bodyOf(
                                homeJson.encodeToString(HomeActionResponse(false, "Missing lang or config")),
                                "application/json"
                            )
                            return
                        }
                        val state = HomeDatabase.saveDraftSingleTranslation(lang, cfg)
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Translation updated", state)),
                            "application/json"
                        )
                    }

                    "rollback" -> {
                        val hid = req.historyId
                        if (hid == null) {
                            ctx.res.status = 400
                            ctx.res.body = bodyOf(
                                homeJson.encodeToString(HomeActionResponse(false, "Missing historyId")),
                                "application/json"
                            )
                            return
                        }
                        val state = HomeDatabase.rollbackToHistory(hid)
                        if (state == null) {
                            ctx.res.status = 404
                            ctx.res.body = bodyOf(
                                homeJson.encodeToString(HomeActionResponse(false, "History version not found")),
                                "application/json"
                            )
                            return
                        }
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Restored to draft", state)),
                            "application/json"
                        )
                    }

                    "reset_default" -> {
                        val state = HomeDatabase.resetDraftToDefault()
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Reset to default", state)),
                            "application/json"
                        )
                    }

                    else -> {
                        ctx.res.status = 400
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(false, "Unknown action: ${req.action}")),
                            "application/json"
                        )
                    }
                }
            }

            else -> {
                ctx.res.status = 405
                ctx.res.body = bodyOf(
                    homeJson.encodeToString(HomeActionResponse(false, "Method not allowed")),
                    "application/json"
                )
            }
        }
    } catch (e: Exception) {
        ctx.res.status = 500
        ctx.res.body = bodyOf(
            homeJson.encodeToString(HomeActionResponse(false, e.message ?: "Internal server error")),
            "application/json"
        )
    }
}
