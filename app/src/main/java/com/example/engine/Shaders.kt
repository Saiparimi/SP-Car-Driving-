package com.example.engine

import android.opengl.GLES30
import android.util.Log

/**
 * OpenGL ES 3.0 PBR-inspired automotive & open-world shader program:
 * - Metallic clearcoat car paint with Fresnel sky reflection
 * - Real see-through automotive glass with sky specular sheen
 * - Automatic night-time building window illumination & glowing streetlamp pools
 * - Real dual forward car headlight beams projected onto world roads at night
 * - Live GPU-textured 3D dashboard screen sampling (zero lag!)
 */
object Shaders {
    const val VERTEX_SHADER = """#version 300 es
        precision highp float;
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        layout(location = 2) in vec3 aColor;
        layout(location = 3) in float aMat;
        layout(location = 4) in vec2 aUv;

        uniform mat4 uMvp;
        uniform mat4 uModel;

        out vec3 vWorldPos;
        out vec3 vNormal;
        out vec3 vColor;
        out float vMat;
        out vec2 vUv;

        void main() {
            vec4 wp = uModel * vec4(aPos, 1.0);
            vWorldPos = wp.xyz;
            vNormal = normalize(mat3(uModel) * aNormal);
            vColor = aColor;
            vMat = aMat;
            vUv = aUv;
            gl_Position = uMvp * vec4(aPos, 1.0);
        }
    """

    const val FRAGMENT_SHADER = """#version 300 es
        precision highp float;

        in vec3 vWorldPos;
        in vec3 vNormal;
        in vec3 vColor;
        in float vMat;
        in vec2 vUv;

        uniform vec3 uCamPos;
        uniform vec3 uSunDir;
        uniform vec3 uSunColor;
        uniform vec3 uSkyTop;
        uniform vec3 uSkyHorizon;
        uniform float uNight;
        uniform float uHeadlights;
        uniform float uBraking;
        uniform vec3 uCarPos;
        uniform vec3 uCarFwd;
        uniform float uUsePaintOverride;
        uniform vec3 uPaintColor;
        uniform float uDrawDist;
        uniform sampler2D uGaugeTex;

        out vec4 fragColor;

        void main() {
            int matId = int(vMat + 0.5);

            // Live 3D dashboard gauge display (crystal clear, self-illuminated)
            if (matId == 7) {
                vec4 tex = texture(uGaugeTex, vUv);
                fragColor = vec4(tex.rgb * 1.15, 1.0);
                return;
            }

            // Night-only streetlamp warm ground glow pool
            if (matId == 15) {
                if (uNight < 0.08) discard;
                float a = clamp(uNight * 0.42, 0.0, 0.45);
                fragColor = vec4(vColor * (1.2 + uNight * 0.5), a);
                return;
            }

            vec3 N = normalize(vNormal);
            vec3 V = normalize(uCamPos - vWorldPos);
            vec3 L = normalize(uSunDir);

            vec3 baseColor = vColor;
            if (matId == 1 && uUsePaintOverride > 0.5) {
                baseColor = uPaintColor;
            }

            // Hemisphere ambient + diffuse sun
            float ndotl = max(dot(N, L), 0.0);
            float hemi = N.y * 0.5 + 0.5;
            vec3 ambient = mix(uSkyHorizon * 0.36, uSkyTop * 0.55, hemi);
            ambient = mix(ambient, vec3(0.05, 0.07, 0.13), uNight * 0.72);

            vec3 lit = baseColor * (ambient + uSunColor * ndotl * mix(1.05, 0.18, uNight));

            // Half-vector specular
            vec3 H = normalize(L + V);
            float ndoth = max(dot(N, H), 0.0);
            float fresnel = pow(1.0 - max(dot(N, V), 0.0), 3.2);
            vec3 skyRefl = mix(uSkyHorizon, uSkyTop, clamp(reflect(-V, N).y * 0.5 + 0.5, 0.0, 1.0));

            float alpha = 1.0;

            if (matId == 1) {
                // Metallic clearcoat car paint
                float specBroad = pow(ndoth, 28.0) * 0.42;
                float specSharp = pow(ndoth, 110.0) * 0.85;
                lit += uSunColor * (specBroad + specSharp) * mix(1.0, 0.35, uNight);
                lit = mix(lit, skyRefl * 1.15, fresnel * 0.42 + 0.08);
            } else if (matId == 2) {
                // Chrome & polished alloy rims
                float spec = pow(ndoth, 80.0) * 1.25;
                lit = mix(lit * 0.55, skyRefl * 1.25, 0.55 + fresnel * 0.35) + uSunColor * spec;
            } else if (matId == 3) {
                // Real see-through tinted automotive glass
                float spec = pow(ndoth, 96.0) * 0.9;
                lit = mix(vec3(0.04, 0.07, 0.11), skyRefl * 1.1, 0.35 + fresnel * 0.5) + uSunColor * spec;
                alpha = clamp(0.32 + fresnel * 0.38, 0.30, 0.76);
            } else if (matId == 4) {
                // Headlights & DRLs
                float boost = mix(0.95, 2.2, max(uHeadlights, uNight * 0.75));
                lit = baseColor * boost;
            } else if (matId == 5) {
                // Taillights & brake glow
                float boost = mix(0.85, 2.3, max(uBraking, uHeadlights * 0.65));
                lit = baseColor * boost;
            } else if (matId == 6) {
                // Satin leather & dashboard trim
                float spec = pow(ndoth, 18.0) * 0.16;
                lit += uSunColor * spec * 0.5 + baseColor * 0.18;
            } else if (matId == 14) {
                // Building windows, streetlamps & Jaipur bazaar neon (dark glass by day -> vivid glowing lights at night!)
                vec3 dayGlass = mix(vec3(0.09, 0.13, 0.19), skyRefl * 0.85, 0.42 + fresnel * 0.35);
                vec3 nightGlow = baseColor * (1.55 + 0.35 * sin(vWorldPos.x * 0.3 + vWorldPos.z * 0.3));
                lit = mix(dayGlass, nightGlow, smoothstep(0.15, 0.82, uNight));
            }

            // Projected dual forward car headlight beams on roads & nearby obstacles at night
            if (uHeadlights > 0.5 && matId != 4 && matId != 5 && matId != 14) {
                vec3 toFrag = vWorldPos - (uCarPos + vec3(0.0, 0.75, 0.0));
                float dist = length(toFrag);
                if (dist > 1.8 && dist < 58.0) {
                    vec3 dir = toFrag / dist;
                    float cone = dot(dir, normalize(uCarFwd));
                    if (cone > 0.80) {
                        float beam = smoothstep(0.80, 0.96, cone) * (1.0 - dist / 58.0);
                        float nightGain = mix(0.28, 1.15, uNight);
                        lit += baseColor * vec3(1.0, 0.96, 0.84) * beam * beam * nightGain;
                    }
                }
            }

            // Atmospheric horizon fog
            float camDist = length(uCamPos - vWorldPos);
            float fogStart = uDrawDist * 0.42;
            float fogFactor = clamp((camDist - fogStart) / (uDrawDist - fogStart), 0.0, 1.0);
            fogFactor = fogFactor * fogFactor;
            vec3 finalCol = mix(lit, uSkyHorizon, fogFactor);

            fragColor = vec4(finalCol, alpha);
        }
    """

    const val SKY_VERTEX_SHADER = """#version 300 es
        precision highp float;
        layout(location = 0) in vec2 aPos;
        out vec2 vNdc;
        void main() {
            vNdc = aPos;
            gl_Position = vec4(aPos, 0.9999, 1.0);
        }
    """

    const val SKY_FRAGMENT_SHADER = """#version 300 es
        precision highp float;
        in vec2 vNdc;
        uniform vec3 uSkyTop;
        uniform vec3 uSkyHorizon;
        uniform vec3 uSunColor;
        uniform vec3 uSunDir;
        uniform mat4 uInvViewProj;
        uniform float uNight;
        out vec4 fragColor;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        void main() {
            vec4 farPt = uInvViewProj * vec4(vNdc, 1.0, 1.0);
            vec3 dir = normalize(farPt.xyz / farPt.w);
            float h = clamp(dir.y, 0.0, 1.0);
            vec3 col = mix(uSkyHorizon, uSkyTop, pow(h, 0.55));

            // Sun or Moon disc
            float sunDot = max(dot(dir, normalize(uSunDir)), 0.0);
            float halo = pow(sunDot, 22.0) * mix(0.45, 0.20, uNight);
            float disc = smoothstep(0.9985, 0.9994, sunDot);
            col += uSunColor * (halo + disc * 1.6);

            // Crisp stars at night
            if (uNight > 0.25 && dir.y > 0.06) {
                vec2 starUv = floor(vec2(atan(dir.z, dir.x) * 90.0, asin(dir.y) * 90.0));
                float rnd = hash21(starUv);
                if (rnd > 0.992) {
                    float starBright = (rnd - 0.992) * 125.0 * smoothstep(0.25, 0.85, uNight) * smoothstep(0.06, 0.28, dir.y);
                    col += vec3(0.88, 0.94, 1.0) * starBright;
                }
            }

            fragColor = vec4(col, 1.0);
        }
    """

    fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("BharatDriveShaders", "Link error: ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val id = GLES30.glCreateShader(type)
        GLES30.glShaderSource(id, src)
        GLES30.glCompileShader(id)
        val status = IntArray(1)
        GLES30.glGetShaderiv(id, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e("BharatDriveShaders", "Compile error ($type): ${GLES30.glGetShaderInfoLog(id)}")
        }
        return id
    }
}
