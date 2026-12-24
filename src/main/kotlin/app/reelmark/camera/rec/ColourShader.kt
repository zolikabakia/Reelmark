package app.reelmark.camera.rec

import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.RmLog

/** The colour pipeline's shaders (docs/COLOUR.md): the camera picture, optionally turned into
 *  RM Log (from sRGB or HLG), optionally through a 3D LUT with tetrahedral or trilinear
 *  interpolation. The LUT is a 3D texture where the GPU has OpenGL ES 3 and external textures in
 *  ESSL 3 ([tex3d]), else a 2D texture with the blue slices as tiles (any GPU). The arithmetic is
 *  the same as [Lut.sample] and [ColourPlan.convertTable], so the clip, the screen and the
 *  analysis copy agree. */
object ColourShader {
    fun vertex(tex3d: Boolean): String = if (tex3d)
        "#version 300 es\nin vec4 aPos; in vec4 aTex; uniform mat4 uST; out vec2 v;" +
                "void main(){ gl_Position = aPos; v = (uST * aTex).xy; }"
    else FramePipeline.VERTEX_SHADER

    private fun f(d: Double) = String.format(java.util.Locale.US, "%.9f", d)

    fun fragment(tex3d: Boolean, convert: ColourPlan.Convert, lut: Boolean, interp: Lut.Interp,
                 strength: app.reelmark.camera.colour.LogStrength = app.reelmark.camera.colour.LogStrength.NORMAL): String {
        val sb = StringBuilder()
        if (tex3d) {
            sb.append("#version 300 es\n#extension GL_OES_EGL_image_external_essl3 : require\n")
                    .append("precision highp float; in vec2 v; out vec4 fragColor; uniform samplerExternalOES s;\n")
                    .append("uniform highp sampler3D uLut; uniform float uN;\n")
                    .append("#define TEX texture\n")
        } else {
            sb.append("#extension GL_OES_EGL_image_external : require\n")
                    .append("#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float; varying highp vec2 v;\n")
                    .append("#else\nprecision mediump float; varying mediump vec2 v;\n#endif\n")
                    .append("uniform samplerExternalOES s; uniform sampler2D uLut; uniform float uN; uniform vec3 uTile;\n")
                    .append("#define TEX texture2D\n")
        }
        // RM Log (RmLog.encode), at the clip's strength (#301)
        val normal = strength == app.reelmark.camera.colour.LogStrength.NORMAL
        sb.append("float rmlog(float x){ return x >= ${f(strength.cut)} ? ${f(RmLog.WHITE)} + ${f(strength.step)} * log2(x) : ${f(RmLog.BLACK)} + ${f(strength.slope)} * x; }\n")
        if (!normal) {
            // a log of another strength as RM Log's own code, for the looks (LogStrength.toRmLog)
            sb.append("float rmlogN(float x){ return x >= ${f(RmLog.CUT)} ? ${f(RmLog.WHITE)} + ${f(RmLog.STEP)} * log2(x) : ${f(RmLog.BLACK)} + ${f(RmLog.SLOPE)} * x; }\n")
            sb.append("float unlog(float y){ return y >= ${f(strength.cutCode)} ? exp2((y - ${f(RmLog.WHITE)}) / ${f(strength.step)}) : max((y - ${f(RmLog.BLACK)}) / ${f(strength.slope)}, 0.0); }\n")
            sb.append("vec3 toRmLog(vec3 c){ return vec3(rmlogN(unlog(c.r)), rmlogN(unlog(c.g)), rmlogN(unlog(c.b))); }\n")
        }
        sb.append("vec3 rmlog3(vec3 x){ return vec3(rmlog(x.r), rmlog(x.g), rmlog(x.b)); }\n")
        sb.append("vec3 fromSrgb(vec3 c){ vec3 lo = c / 12.92; vec3 hi = pow((c + 0.055) / 1.055, vec3(2.4));" +
                " return rmlog3(mix(hi, lo, step(c, vec3(0.04045)))); }\n")
        sb.append("float hlg(float c){ return c <= 0.5 ? c * c / 3.0 : (exp((c - 0.55991073) / 0.17883277) + 0.28466892) / 12.0; }\n")
        sb.append("vec3 fromHlg(vec3 c){ return rmlog3(vec3(hlg(c.r), hlg(c.g), hlg(c.b)) * ${f(ColourPlan.HLG_SCALE)}); }\n")
        // HLG to Rec.709 SDR (#471): as Transfer.hlgTo709, the highlights rolled off and the colours
        // outside Rec.709 brought towards grey of the same luminance (1.2.2, #475)
        val m = app.reelmark.camera.colour.Transfer.BT2020_TO_709
        val knee = app.reelmark.camera.colour.Transfer.KNEE
        sb.append("float oetf709(float x){ return x < 0.018 ? 4.5 * x : 1.099 * pow(x, 0.45) - 0.099; }\n")
        sb.append("float shoulder(float y){ return y <= ${f(knee)} ? y : ${f(knee)} + ${f(1.0 - knee)} * (y - ${f(knee)}) / ((y - ${f(knee)}) + ${f(1.0 - knee)}); }\n")
        sb.append("float gamutLim(float c, float y){ float d = c - y; return (c > 1.0 && d > 0.0) ? (1.0 - y) / d : ((c < 0.0 && d < 0.0) ? -y / d : 1.0); }\n")
        sb.append("vec3 fitGamut(vec3 c){ float y = clamp(dot(c, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);" +
                " float t = min(1.0, min(gamutLim(c.r, y), min(gamutLim(c.g, y), gamutLim(c.b, y))));" +
                " return clamp(vec3(y) + t * (c - vec3(y)), 0.0, 1.0); }\n")
        sb.append("vec3 hlgTo709(vec3 c){ vec3 l = vec3(hlg(c.r), hlg(c.g), hlg(c.b)) * ${f(ColourPlan.HLG_SCALE)};" +
                " vec3 o = vec3(dot(vec3(${f(m[0])}, ${f(m[1])}, ${f(m[2])}), l), dot(vec3(${f(m[3])}, ${f(m[4])}, ${f(m[5])}), l)," +
                " dot(vec3(${f(m[6])}, ${f(m[7])}, ${f(m[8])}), l));" +
                " float y = dot(o, vec3(0.2126, 0.7152, 0.0722)); if (y > 0.0) o *= shoulder(y) / y; o = fitGamut(o);" +
                " return vec3(oetf709(o.r), oetf709(o.g), oetf709(o.b)); }\n")
        if (tex3d) {
            sb.append("vec3 node(vec3 i){ return TEX(uLut, (i + 0.5) / uN).rgb; }\n")
        } else {
            // uTile = (columns, 1 / width, 1 / height); the blue index picks the tile
            sb.append("vec2 tile(float z){ float ty = floor((z + 0.5) / uTile.x); return vec2(z - ty * uTile.x, ty) * uN; }\n")
            sb.append("vec3 node(vec3 i){ return TEX(uLut, (tile(i.b) + i.rg + 0.5) * uTile.yz).rgb; }\n")
        }
        if (interp == Lut.Interp.TETRAHEDRAL) {
            sb.append("""vec3 lut(vec3 c){
  vec3 p = clamp(c, 0.0, 1.0) * (uN - 1.0);
  vec3 b0 = min(floor(p), vec3(uN - 2.0));
  vec3 f = p - b0;
  vec3 v1; vec3 v2; vec4 w;
  if (f.r >= f.g) {
    if (f.g >= f.b) { v1 = vec3(1.0, 0.0, 0.0); v2 = vec3(1.0, 1.0, 0.0); w = vec4(1.0 - f.r, f.r - f.g, f.g - f.b, f.b); }
    else if (f.r >= f.b) { v1 = vec3(1.0, 0.0, 0.0); v2 = vec3(1.0, 0.0, 1.0); w = vec4(1.0 - f.r, f.r - f.b, f.b - f.g, f.g); }
    else { v1 = vec3(0.0, 0.0, 1.0); v2 = vec3(1.0, 0.0, 1.0); w = vec4(1.0 - f.b, f.b - f.r, f.r - f.g, f.g); }
  } else {
    if (f.r >= f.b) { v1 = vec3(0.0, 1.0, 0.0); v2 = vec3(1.0, 1.0, 0.0); w = vec4(1.0 - f.g, f.g - f.r, f.r - f.b, f.b); }
    else if (f.g >= f.b) { v1 = vec3(0.0, 1.0, 0.0); v2 = vec3(0.0, 1.0, 1.0); w = vec4(1.0 - f.g, f.g - f.b, f.b - f.r, f.r); }
    else { v1 = vec3(0.0, 0.0, 1.0); v2 = vec3(0.0, 1.0, 1.0); w = vec4(1.0 - f.b, f.b - f.g, f.g - f.r, f.r); }
  }
  return w.x * node(b0) + w.y * node(b0 + v1) + w.z * node(b0 + v2) + w.w * node(b0 + 1.0);
}
""")
        } else if (tex3d) {
            // the texture unit's own trilinear filtering
            sb.append("vec3 lut(vec3 c){ return TEX(uLut, (clamp(c, 0.0, 1.0) * (uN - 1.0) + 0.5) / uN).rgb; }\n")
        } else {
            // bilinear within the two nearest blue slices, then between them
            sb.append("""vec3 lut(vec3 c){
  vec3 p = clamp(c, 0.0, 1.0) * (uN - 1.0);
  float z0 = min(floor(p.b), uN - 2.0);
  vec2 rg = p.rg + 0.5;
  vec3 a = TEX(uLut, (tile(z0) + rg) * uTile.yz).rgb;
  vec3 b = TEX(uLut, (tile(z0 + 1.0) + rg) * uTile.yz).rgb;
  return mix(a, b, p.b - z0);
}
""")
        }
        sb.append("void main(){ vec3 c = TEX(s, v).rgb;")
        when (convert) {
            ColourPlan.Convert.FROM_SRGB -> sb.append(" c = fromSrgb(c);")
            ColourPlan.Convert.FROM_HLG -> sb.append(" c = fromHlg(c);")
            ColourPlan.Convert.HLG_TO_709 -> sb.append(" c = hlgTo709(c);")
            ColourPlan.Convert.NONE -> Unit
        }
        if (lut) sb.append(if (normal) " c = lut(c);" else " c = lut(toRmLog(c));")
        sb.append(if (tex3d) " fragColor = vec4(c, 1.0); }" else " gl_FragColor = vec4(c, 1.0); }")
        return sb.toString()
    }
}
