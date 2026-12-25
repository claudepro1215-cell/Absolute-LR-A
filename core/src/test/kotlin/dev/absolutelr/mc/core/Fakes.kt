package dev.absolutelr.mc.core

import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest

class FakeHttp(private val pages: MutableMap<String, () -> ByteArray> = mutableMapOf()) : Http {
    val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    val posts = mutableListOf<Pair<String, String>>()
    var onPost: (String, String) -> Http.Reply = { url, _ -> error("POST inesperado a $url") }

    fun page(url: String, body: String) { pages[url] = { body.encodeToByteArray() } }
    fun page(url: String, body: () -> ByteArray) { pages[url] = body }

    override fun get(url: String, headers: Map<String, String>): InputStream {
        asked += url
        return ByteArrayInputStream((pages[url] ?: throw HttpException(404, url, ""))())
    }

    override fun post(url: String, body: String, contentType: String, headers: Map<String, String>): Http.Reply {
        posts += url to body
        return onPost(url, body)
    }
}

fun tempDir(): File = Files.createTempDirectory("lr").toFile().apply { deleteOnExit() }

fun hash(text: String): String = MessageDigest.getInstance("SHA-1").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }

const val LIBS = "https://libraries.minecraft.net"

fun library(name: String, rules: String = "") =
    """{"name":"$name","downloads":{"artifact":{"path":"${Library.mavenPath(name)}","url":"$LIBS/${Library.mavenPath(name)}","sha1":"${hash(name)}","size":${name.length}}}$rules}"""

/** Same shape as Mojang's file for a recent version, cut down to what the launcher reads. */
val MODERN = """
{"id":"26.4","type":"release","mainClass":"net.minecraft.client.main.Main","javaVersion":{"component":"java-runtime","majorVersion":25},
 "assetIndex":{"id":"31","url":"https://piston-meta.mojang.com/31.json","sha1":"${hash("index")}","size":5},
 "downloads":{"client":{"url":"https://piston-data.mojang.com/client.jar","sha1":"${hash("client")}","size":6}},
 "libraries":[
  ${library("org.lwjgl:lwjgl:3.4.1")},
  ${library("org.lwjgl:lwjgl:3.4.1:natives-linux", ""","rules":[{"action":"allow","os":{"name":"linux"}}]""")},
  ${library("com.mojang:brigadier:1.3.10")},
  ${library("net.java.dev.jna:jna:5.19.1-mojang")},
  ${library("ca.weblite:java-objc-bridge:1.1", ""","rules":[{"action":"allow","os":{"name":"osx"}}]""")}
 ],
 "arguments":{
  "jvm":[{"rules":[{"action":"allow","os":{"name":"osx"}}],"value":["-XstartOnFirstThread"]},
         {"rules":[{"action":"allow","os":{"arch":"x86"}}],"value":"-Xss1M"},
         "-Djava.library.path=${'$'}{natives_directory}","-Dio.netty.native.workdir=${'$'}{natives_directory}",
         "-Dminecraft.launcher.brand=${'$'}{launcher_name}","-cp","${'$'}{classpath}"],
  "game":["--username","${'$'}{auth_player_name}","--accessToken","${'$'}{auth_access_token}","--gameDir","${'$'}{game_directory}","--assetIndex","${'$'}{assets_index_name}",
         {"rules":[{"action":"allow","features":{"is_demo_user":true}}],"value":"--demo"},
         {"rules":[{"action":"allow","features":{"has_custom_resolution":true}}],"value":["--width","${'$'}{resolution_width}","--height","${'$'}{resolution_height}"]},
         {"rules":[{"action":"allow","features":{"is_quick_play_singleplayer":true}}],"value":["--quickPlaySingleplayer","${'$'}{quickPlaySingleplayer}"]}]}}
"""

val OLD = """
{"id":"1.8.9","type":"release","mainClass":"net.minecraft.client.main.Main","assets":"1.8",
 "minecraftArguments":"--username ${'$'}{auth_player_name} --gameDir ${'$'}{game_directory} --accessToken ${'$'}{auth_access_token} --userType ${'$'}{user_type}",
 "libraries":[
  ${library("org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209")},
  {"name":"org.lwjgl.lwjgl:lwjgl-platform:2.9.4-nightly-20150209","downloads":{"classifiers":{"natives-linux":{"path":"x","url":"y","sha1":"z","size":1}}}},
  ${library("com.google.guava:guava:17.0")}]}
"""
