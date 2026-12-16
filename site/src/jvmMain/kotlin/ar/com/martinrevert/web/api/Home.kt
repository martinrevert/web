package ar.com.martinrevert.web.api

import ar.com.martinrevert.web.db.HomeDatabase
import ar.com.martinrevert.web.i18n.HomeTranslator
import ar.com.martinrevert.web.model.HomeActionRequest
import ar.com.martinrevert.web.model.HomeActionResponse
import ar.com.martinrevert.web.model.HomeAdminStateResponse
import ar.com.martinrevert.web.model.HomePageConfig
import ar.com.martinrevert.web.model.HomeTranslationJobStatus
import com.varabyte.kobweb.api.Api
import com.varabyte.kobweb.api.ApiContext
import com.varabyte.kobweb.api.http.HttpMethod
import com.varabyte.kobweb.api.http.bodyOf
import com.varabyte.kobweb.api.http.text
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.concurrent.Executors

private val homeJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal object HomeTranslationManager {
    @Volatile
    var currentStatus: HomeTranslationJobStatus = HomeTranslationJobStatus()
        private set

    internal var runAsync: Boolean = true

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "home-cms-translator").apply { isDaemon = true }
    }

    internal fun resetForTest() {
        currentStatus = HomeTranslationJobStatus()
    }

    fun startDelta(
        configId: Long,
        previousBase: HomePageConfig?,
        newBase: HomePageConfig,
        existingTranslations: Map<String, HomePageConfig>
    ) {
        val deltaPreview = HomeTranslator.computeDeltaTexts(previousBase, newBase, existingTranslations)
        if (deltaPreview.isEmpty()) {
            val synced = HomeTranslator.syncLayoutPreservingTexts(newBase, existingTranslations)
            if (synced.isNotEmpty()) {
                HomeDatabase.saveTranslationsForConfigId(configId, synced)
            }
            currentStatus = HomeTranslationJobStatus(
                status = "DONE",
                message = "No text changes; layout synced (${synced.size + 1}/8)",
                translatedCount = synced.size + 1,
                updatedAt = Instant.now().toString()
            )
            return
        }

        currentStatus = HomeTranslationJobStatus(
            status = "RUNNING",
            message = "Translating ${deltaPreview.size} modified field(s) into 8 languages...",
            translatedCount = existingTranslations.size + 1,
            updatedAt = Instant.now().toString()
        )

        val task = Runnable {
            try {
                val res = HomeTranslator.translateDelta(previousBase, newBase, existingTranslations)
                if (res.translations.isNotEmpty() && res.warnings.isEmpty()) {
                    HomeDatabase.saveTranslationsForConfigId(configId, res.translations)
                    currentStatus = HomeTranslationJobStatus(
                        status = "DONE",
                        message = "Translated ${res.sentFieldCount} field(s) (${res.translations.size + 1}/8)",
                        translatedCount = res.translations.size + 1,
                        updatedAt = Instant.now().toString()
                    )
                } else {
                    if (res.translations.isNotEmpty()) {
                        HomeDatabase.saveTranslationsForConfigId(configId, res.translations)
                    }
                    currentStatus = HomeTranslationJobStatus(
                        status = "ERROR",
                        message = res.warnings.joinToString("; ").ifBlank { "No translations returned by n8n" },
                        translatedCount = res.translations.size + 1,
                        updatedAt = Instant.now().toString()
                    )
                }
            } catch (e: Exception) {
                currentStatus = HomeTranslationJobStatus(
                    status = "ERROR",
                    message = e.message ?: "Translation failed",
                    translatedCount = 1,
                    updatedAt = Instant.now().toString()
                )
            }
        }

        if (runAsync) {
            executor.submit(task)
        } else {
            task.run()
        }
    }
}

private fun HomeAdminStateResponse.withJob(): HomeAdminStateResponse =
    copy(translationJob = HomeTranslationManager.currentStatus)

@Api
suspend fun home(ctx: ApiContext) {
    try {
        when (ctx.req.method) {
            HttpMethod.GET -> {
                val mode = ctx.req.params["mode"]
                if (mode == "admin") {
                    val state = HomeDatabase.getAdminState().withJob()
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
                        val state = HomeDatabase.saveDraft(cfg, req.note).withJob()
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Draft saved", state)),
                            "application/json"
                        )
                    }

                    "publish_only" -> {
                        val currentAdmin = HomeDatabase.getAdminState()
                        val base = req.config ?: currentAdmin.draft
                        val existingTranslations = HomeDatabase.getPublishedTranslations() + currentAdmin.draftTranslations
                        val synced = HomeTranslator.syncLayoutPreservingTexts(base, existingTranslations)
                        val state = HomeDatabase.publish(base, synced, req.note).withJob()
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Published without translation", state)),
                            "application/json"
                        )
                    }

                    "publish" -> {
                        val currentAdmin = HomeDatabase.getAdminState()
                        val previousPublished = currentAdmin.published
                        val existingTranslations = HomeDatabase.getPublishedTranslations() + currentAdmin.draftTranslations
                        val base = req.config ?: currentAdmin.draft
                        val syncedInitial = HomeTranslator.syncLayoutPreservingTexts(base, existingTranslations)
                        HomeDatabase.publish(base, syncedInitial, req.note)
                        val pubId = HomeDatabase.getLatestConfigId("PUBLISHED")
                        if (pubId != null) {
                            HomeTranslationManager.startDelta(pubId, previousPublished, base, existingTranslations)
                        }
                        val state = HomeDatabase.getAdminState().withJob()
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Published", state)),
                            "application/json"
                        )
                    }

                    "retranslate" -> {
                        val currentAdmin = HomeDatabase.getAdminState()
                        val previousPublished = currentAdmin.published
                        val existingTranslations = HomeDatabase.getPublishedTranslations() + currentAdmin.draftTranslations
                        val base = req.config ?: currentAdmin.draft
                        HomeDatabase.saveDraft(base, req.note)
                        val draftId = HomeDatabase.getLatestConfigId("DRAFT")
                        if (draftId != null) {
                            HomeTranslationManager.startDelta(draftId, previousPublished, base, existingTranslations)
                        }
                        val state = HomeDatabase.getAdminState().withJob()
                        ctx.res.body = bodyOf(
                            homeJson.encodeToString(HomeActionResponse(true, "Translating", state)),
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
                        val state = HomeDatabase.saveDraftSingleTranslation(lang, cfg).withJob()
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
                        val state = HomeDatabase.rollbackToHistory(hid)?.withJob()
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
                        val state = HomeDatabase.resetDraftToDefault().withJob()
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
