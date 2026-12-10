package com.recopilavideos.app.update

import com.recopilavideos.app.youtube.call
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Información de una versión publicada en GitHub Releases. */
data class ReleaseInfo(
    val version: String,
    val tag: String,
    val name: String,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long?,
    val pageUrl: String,
)

/**
 * Consulta la última Release pública del repositorio en GitHub y la compara con la versión
 * instalada. No necesita credenciales (API pública de GitHub).
 */
class UpdateChecker(
    private val client: OkHttpClient,
    private val repo: String = UpdateConfig.GITHUB_REPO,
    private val apiBase: String = "https://api.github.com",
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Devuelve la última versión publicada, o null si no hay Releases con APK. */
    suspend fun latest(): ReleaseInfo? {
        val req = Request.Builder()
            .url("$apiBase/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "RecopilaVideos-Android")
            .get().build()
        return client.call(req) { resp ->
            if (resp.code == 404) return@call null
            if (!resp.isSuccessful) throw java.io.IOException("GitHub respondió HTTP ${resp.code}")
            parse(resp.body?.string().orEmpty())
        }
    }

    fun parse(body: String): ReleaseInfo? {
        val o = json.parseToJsonElement(body).jsonObject
        if (o["draft"]?.jsonPrimitive?.booleanOrNull == true || o["prerelease"]?.jsonPrimitive?.booleanOrNull == true) return null
        val tag = o["tag_name"]?.jsonPrimitive?.contentOrNull ?: return null
        val assets = o["assets"] as? JsonArray ?: return null
        val apk = assets.map { it.jsonObject }.firstOrNull {
            it["name"]?.jsonPrimitive?.contentOrNull?.endsWith(".apk", ignoreCase = true) == true
        } ?: return null
        return ReleaseInfo(
            version = tag.removePrefix("v").removePrefix("V"),
            tag = tag,
            name = o["name"]?.jsonPrimitive?.contentOrNull ?: tag,
            notes = o["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            apkUrl = apk["browser_download_url"]!!.jsonPrimitive.content,
            apkSize = apk["size"]?.jsonPrimitive?.longOrNull,
            pageUrl = o["html_url"]?.jsonPrimitive?.contentOrNull ?: "https://github.com/$repo/releases",
        )
    }

    companion object {
        /** true si [candidate] es una versión posterior a [current] (formato x.y.z). */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-')
                .split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}

object UpdateConfig {
    /** Repositorio público donde se publican las versiones (propietario/nombre). */
    const val GITHUB_REPO = "JoseBueno89/RecopilaVideos"
    val GITHUB_URL = "https://github.com/$GITHUB_REPO"
}
