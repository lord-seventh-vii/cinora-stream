package com.example.player

import android.content.Context
import android.opengl.GLES20
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

/**
 * Anime4K for Plexo: the classic Anime4K line-art upscaler (bloc97, MIT), run on the phone's GPU
 * as four shader passes on every video frame:
 *   1. upscale towards the screen's resolution and measure brightness,
 *   2. push colour: thin out blurry dark line-art,
 *   3. find edges (gradient),
 *   4. push gradient: pull edges sharp.
 *
 * It only switches on for animated videos (anime, cartoons, animation channels), and only when
 * the Settings switch is on. Normal videos never go through it.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
object Anime4K {
  private lateinit var app: Context
  private val prefs by lazy { app.getSharedPreferences("plexo_feed", Context.MODE_PRIVATE) }

  private val _enabled = MutableStateFlow(true)
  val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
  /** True while the current video is being enhanced. */
  private val _active = MutableStateFlow(false)
  val active: StateFlow<Boolean> = _active.asStateFlow()

  @Volatile private var pipelineUsed = false
  private var lastItem: PlexoMediaItem? = null
  private val main = Handler(Looper.getMainLooper())

  fun init(context: Context) {
    if (::app.isInitialized) return
    app = context.applicationContext
    _enabled.value = com.example.core.Features.ANIME4K && prefs.getBoolean("anime4k_auto", true)
  }

  fun setEnabled(on: Boolean) {
    _enabled.value = com.example.core.Features.ANIME4K && on
    prefs.edit().putBoolean("anime4k_auto", on).apply()
    applyFor(lastItem)
  }

  // ---------- spotting animated videos ----------

  private val animeWords =
    listOf(
      "anime", "animated", "animation", "cartoon", "amv", "crunchyroll", "muse asia", "ani-one", "aniplex",
      "toei", "mappa", "ufotable", "kyoto animation", "studio ghibli", "ghibli", "pixar", "dreamworks",
      "disney junior", "cartoon network", "nickelodeon", "pokemon", "pokémon", "one piece", "naruto", "boruto",
      "dragon ball", "demon slayer", "kimetsu", "jujutsu kaisen", "attack on titan", "shingeki", "my hero academia",
      "boku no hero", "chainsaw man", "spy x family", "bleach", "doraemon", "shinchan", "shin chan", "frieren",
      "solo leveling", "oshi no ko", "hunter x hunter", "death note", "evangelion", "gundam", "sailor moon",
      "beyblade", "ben 10", "tom and jerry", "peppa pig", "cocomelon", "simpsons", "family guy", "rick and morty",
      "avatar the last airbender", "the legend of korra", "arcane", "spongebob", "op ", " ed ", "opening",
      "endings", "episode", "ep.", "ep ", "sub indo", "dub", "subbed", "dubbed", "manga", "isekai", "chibi",
      "アニメ", "第", "話"
    )
  // Words that on their own are too broad: they only count together with a stronger hint.
  private val weak = setOf("op ", " ed ", "opening", "endings", "episode", "ep.", "ep ", "sub indo", "dub", "subbed", "dubbed", "第", "話")

  fun looksAnimated(item: PlexoMediaItem): Boolean {
    val tags = listOfNotNull(item.category, item.pluginId, item.sourceLabel).joinToString(" ").lowercase()
    if (tags.contains("anime") || tags.contains("cartoon") || tags.contains("animation")) return true
    val text = (item.title + " " + item.creator).lowercase()
    val strong = animeWords.count { it !in weak && text.contains(it) }
    val weakHits = animeWords.count { it in weak && text.contains(it) }
    return strong >= 1 || weakHits >= 3
  }

  // ---------- turning it on and off ----------

  /** Call before the player prepares an item (and when the playing item changes). */
  fun applyFor(item: PlexoMediaItem?) {
    lastItem = item
    val run = Runnable { applyNow(item) }
    if (Looper.myLooper() == Looper.getMainLooper()) run.run() else main.post(run)
  }

  private fun applyNow(item: PlexoMediaItem?) {
    if (!::app.isInitialized) return
    val exo = PlaybackService.exoPlayer ?: return
    val want = _enabled.value && item != null && looksAnimated(item)
    if (want == _active.value && (want || !pipelineUsed)) return
    runCatching {
      if (want) {
        exo.setVideoEffects(effects())
        pipelineUsed = true
        _active.value = true
      } else if (pipelineUsed) {
        exo.setVideoEffects(emptyList())
        _active.value = false
      }
    }.onFailure { _active.value = false }
  }

  private fun effects(): List<Effect> {
    val dm = app.resources.displayMetrics
    // The height the video has when full screen (the short side of the screen).
    val screenH = min(dm.widthPixels, dm.heightPixels).coerceIn(720, 2160)
    return listOf(
      pass(UPSCALE_LUMA, screenH, Kind.UPSCALE),
      pass(PUSH_COLOR, screenH, Kind.SAME),
      pass(GRADIENT, screenH, Kind.SAME),
      pass(PUSH_GRADIENT, screenH, Kind.SAME)
    )
  }

  private enum class Kind { UPSCALE, SAME }

  private fun pass(fragment: String, screenH: Int, kind: Kind): GlEffect =
    object : GlEffect {
      override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        Pass(fragment, screenH, kind, useHdr)
    }

  private class Pass(fragment: String, private val screenH: Int, private val kind: Kind, useHdr: Boolean) :
    BaseGlShaderProgram(useHdr, 1) {
    private val program: GlProgram =
      try {
        GlProgram(VERTEX, fragment)
      } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
      }
    private var inW = 1
    private var inH = 1
    private var scale = 1f

    init {
      program.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
      inW = max(1, inputWidth)
      inH = max(1, inputHeight)
      if (kind == Kind.SAME) {
        scale = 1f
        return Size(inW, inH)
      }
      // Up to 2x, never past the screen; small phones keep the source size.
      val outH = min(inH * 2, max(inH, screenH))
      scale = outH.toFloat() / inH
      val outW = ((inW * scale).toInt() / 2) * 2
      return Size(max(2, outW), max(2, outH))
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
      try {
        program.use()
        program.setSamplerTexIdUniform("uTex", inputTexId, 0)
        // "IfPresent": a pass that doesn't use a value has it optimised away by the GPU compiler.
        program.setFloatsUniformIfPresent("uTexel", floatArrayOf(1f / inW, 1f / inH))
        // Anime4K 0.9 strengths depend on the upscale factor.
        val s = (if (kind == Kind.UPSCALE) scale else 2f).coerceAtLeast(1f)
        program.setFloatsUniformIfPresent("uColorStrength", floatArrayOf(min(s / 6f, 1f) + 0.12f))
        program.setFloatsUniformIfPresent("uGradStrength", floatArrayOf(min(s / 2f, 1f)))
        program.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
      } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e, presentationTimeUs)
      }
    }

    override fun release() {
      super.release()
      try {
        program.delete()
      } catch (e: GlUtil.GlException) {
        throw VideoFrameProcessingException(e)
      }
    }
  }

  // ---------- shaders (GLSL ES 2.0) ----------

  private const val VERTEX =
    """
attribute vec4 aFramePosition;
varying vec2 vTex;
void main() {
  gl_Position = aFramePosition;
  vTex = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
}
"""

  private const val HEAD =
    """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uTexel;
uniform float uColorStrength;
uniform float uGradStrength;
varying vec2 vTex;
"""

  // Pass 1: bilinear upscale (the output is bigger than the input) + brightness into alpha.
  private const val UPSCALE_LUMA =
    HEAD +
      """
void main() {
  vec4 c = texture2D(uTex, vTex);
  float l = dot(c.rgb, vec3(0.299, 0.587, 0.114));
  gl_FragColor = vec4(c.rgb, l);
}
"""

  private const val NEIGHBOURS =
    """
  vec2 d = uTexel;
  vec4 tl = texture2D(uTex, vTex + vec2(-d.x, -d.y));
  vec4 tc = texture2D(uTex, vTex + vec2(0.0, -d.y));
  vec4 tr = texture2D(uTex, vTex + vec2(d.x, -d.y));
  vec4 ml = texture2D(uTex, vTex + vec2(-d.x, 0.0));
  vec4 mc = texture2D(uTex, vTex);
  vec4 mr = texture2D(uTex, vTex + vec2(d.x, 0.0));
  vec4 bl = texture2D(uTex, vTex + vec2(-d.x, d.y));
  vec4 bc = texture2D(uTex, vTex + vec2(0.0, d.y));
  vec4 br = texture2D(uTex, vTex + vec2(d.x, d.y));
"""

  // Pass 2: push colour. Where a pixel sits on the dark side of an edge, blend it towards the
  // light side, which thins the soft dark outlines left by upscaling.
  private const val PUSH_COLOR =
    HEAD +
      """
float max3(float a, float b, float c) { return max(max(a, b), c); }
float min3(float a, float b, float c) { return min(min(a, b), c); }
vec4 largest(vec4 cc, vec4 best, vec4 a, vec4 b, vec4 c) {
  vec4 n = cc * (1.0 - uColorStrength) + ((a + b + c) / 3.0) * uColorStrength;
  return n.a > best.a ? n : best;
}
void main() {
""" + NEIGHBOURS + """
  vec4 best = mc;
  float maxDark; float minLight;
  maxDark = max3(br.a, bc.a, bl.a); minLight = min3(tl.a, tc.a, tr.a);
  if (minLight > mc.a && minLight > maxDark) { best = largest(mc, best, tl, tc, tr); }
  else { maxDark = max3(tl.a, tc.a, tr.a); minLight = min3(br.a, bc.a, bl.a);
    if (minLight > mc.a && minLight > maxDark) { best = largest(mc, best, br, bc, bl); } }
  maxDark = max3(mc.a, ml.a, bc.a); minLight = min3(mr.a, tc.a, tr.a);
  if (minLight > maxDark) { best = largest(mc, best, mr, tc, tr); }
  else { maxDark = max3(mc.a, mr.a, tc.a); minLight = min3(bl.a, ml.a, bc.a);
    if (minLight > maxDark) { best = largest(mc, best, bl, ml, bc); } }
  maxDark = max3(ml.a, tl.a, bl.a); minLight = min3(mr.a, br.a, tr.a);
  if (minLight > mc.a && minLight > maxDark) { best = largest(mc, best, mr, br, tr); }
  else { maxDark = max3(mr.a, br.a, tr.a); minLight = min3(ml.a, tl.a, bl.a);
    if (minLight > mc.a && minLight > maxDark) { best = largest(mc, best, ml, tl, bl); } }
  maxDark = max3(mc.a, ml.a, tc.a); minLight = min3(mr.a, br.a, bc.a);
  if (minLight > maxDark) { best = largest(mc, best, mr, br, bc); }
  else { maxDark = max3(mc.a, mr.a, bc.a); minLight = min3(tc.a, ml.a, tl.a);
    if (minLight > maxDark) { best = largest(mc, best, tc, ml, tl); } }
  gl_FragColor = vec4(best.rgb, dot(best.rgb, vec3(0.299, 0.587, 0.114)));
}
"""

  // Pass 3: edge strength (Sobel), stored inverted in alpha.
  private const val GRADIENT =
    HEAD +
      """
void main() {
""" + NEIGHBOURS + """
  float gx = -tl.a + tr.a - 2.0 * ml.a + 2.0 * mr.a - bl.a + br.a;
  float gy = -tl.a - 2.0 * tc.a - tr.a + bl.a + 2.0 * bc.a + br.a;
  float g = sqrt(gx * gx + gy * gy);
  gl_FragColor = vec4(mc.rgb, 1.0 - clamp(g, 0.0, 1.0));
}
"""

  // Pass 4: push gradient. Pull pixels next to an edge towards the side the edge belongs to,
  // which makes line-art crisp. The result is the final picture.
  private const val PUSH_GRADIENT =
    HEAD +
      """
float max3(float a, float b, float c) { return max(max(a, b), c); }
float min3(float a, float b, float c) { return min(min(a, b), c); }
vec4 avg(vec4 cc, vec4 a, vec4 b, vec4 c) {
  return cc * (1.0 - uGradStrength) + ((a + b + c) / 3.0) * uGradStrength;
}
void main() {
""" + NEIGHBOURS + """
  vec4 o = mc;
  float maxDark; float minLight; bool done = false;
  maxDark = max3(br.a, bc.a, bl.a); minLight = min3(tl.a, tc.a, tr.a);
  if (minLight > mc.a && minLight > maxDark) { o = avg(mc, tl, tc, tr); done = true; }
  else { maxDark = max3(tl.a, tc.a, tr.a); minLight = min3(br.a, bc.a, bl.a);
    if (minLight > mc.a && minLight > maxDark) { o = avg(mc, br, bc, bl); done = true; } }
  if (!done) {
    maxDark = max3(mc.a, ml.a, bc.a); minLight = min3(mr.a, tc.a, tr.a);
    if (minLight > maxDark) { o = avg(mc, mr, tc, tr); done = true; }
    else { maxDark = max3(mc.a, mr.a, tc.a); minLight = min3(bl.a, ml.a, bc.a);
      if (minLight > maxDark) { o = avg(mc, bl, ml, bc); done = true; } }
  }
  if (!done) {
    maxDark = max3(ml.a, tl.a, bl.a); minLight = min3(mr.a, br.a, tr.a);
    if (minLight > mc.a && minLight > maxDark) { o = avg(mc, mr, br, tr); done = true; }
    else { maxDark = max3(mr.a, br.a, tr.a); minLight = min3(ml.a, tl.a, bl.a);
      if (minLight > mc.a && minLight > maxDark) { o = avg(mc, ml, tl, bl); done = true; } }
  }
  if (!done) {
    maxDark = max3(mc.a, ml.a, tc.a); minLight = min3(mr.a, br.a, bc.a);
    if (minLight > maxDark) { o = avg(mc, mr, br, bc); }
    else { maxDark = max3(mc.a, mr.a, bc.a); minLight = min3(tc.a, ml.a, tl.a);
      if (minLight > maxDark) { o = avg(mc, tc, ml, tl); } }
  }
  gl_FragColor = vec4(o.rgb, 1.0);
}
"""
}
