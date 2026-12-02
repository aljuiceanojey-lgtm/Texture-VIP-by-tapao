package com.example.twistflat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import org.lwjgl.opengl.*;
import java.nio.FloatBuffer;

public class ScreenShader {

    private int program;
    private int vao, vbo;
    private int samplerLoc, resolutionLoc;
    private boolean initialized;
    private int tempFbo, tempTex;
    private int tempW, tempH;

    private static final String VERT_SRC = """
        #version 150
        in vec2 aPos;
        in vec2 aUV;
        out vec2 vTexCoord;
        void main() {
            vTexCoord = aUV;
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
        """;

    private static final String FRAG_SRC = """
        #version 150
        uniform sampler2D uDiffuse;
        uniform vec2 uResolution;

        in vec2 vTexCoord;
        out vec4 fragColor;

        void main() {
            vec2 uv  = vTexCoord;
            vec2 ctr = vec2(0.5, 0.5);
            vec2 d   = uv - ctr;

            float aspect = uResolution.x / uResolution.y;
            d.x *= aspect;

            float dist = length(d);
            float twistAngle = dist * 2.5;
            float c = cos(twistAngle);
            float s = sin(twistAngle);
            d = vec2(c * d.x - s * d.y,
                     s * d.x + c * d.y);

            d.y *= 0.55;

            d.x /= aspect;

            vec2 finalUV = d + ctr;
            fragColor = texture(uDiffuse, clamp(finalUV, 0.0, 1.0));
        }
        """;

    private void init() {
        int vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        GL20.glShaderSource(vs, VERT_SRC);
        GL20.glCompileShader(vs);
        check(vs, "vertex");

        int fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        GL20.glShaderSource(fs, FRAG_SRC);
        GL20.glCompileShader(fs);
        check(fs, "fragment");

        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, vs);
        GL20.glAttachShader(program, fs);
        GL20.glBindAttribLocation(program, 0, "aPos");
        GL20.glBindAttribLocation(program, 1, "aUV");
        GL20.glLinkProgram(program);

        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL20.GL_FALSE)
            throw new RuntimeException("Link: " + GL20.glGetProgramInfoLog(program));

        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);

        samplerLoc    = GL20.glGetUniformLocation(program, "uDiffuse");
        resolutionLoc = GL20.glGetUniformLocation(program, "uResolution");

        vao = GL30.glGenVertexArrays();
        vbo = GL20.glGenBuffers();
        GL30.glBindVertexArray(vao);
        GL20.glBindBuffer(GL20.GL_ARRAY_BUFFER, vbo);

        float[] verts = {
            -1,-1,0,0,  1,-1,1,0,  1,1,1,1,
            -1,-1,0,0,  1,1,1,1,  -1,1,0,1
        };
        FloatBuffer buf = org.lwjgl.BufferUtils.createFloatBuffer(verts.length);
        buf.put(verts).flip();
        GL20.glBufferData(GL20.GL_ARRAY_BUFFER, buf, GL20.GL_STATIC_DRAW);

        GL20.glVertexAttribPointer(0, 2, GL20.GL_FLOAT, false, 16, 0);
        GL20.glEnableVertexAttribArray(0);
        GL20.glVertexAttribPointer(1, 2, GL20.GL_FLOAT, false, 16, 8);
        GL20.glEnableVertexAttribArray(1);

        GL30.glBindVertexArray(0);
        initialized = true;
    }

    private static void check(int id, String kind) {
        if (GL20.glGetShaderi(id, GL20.GL_COMPILE_STATUS) == GL20.GL_FALSE)
            throw new RuntimeException(kind + ": " + GL20.glGetShaderInfoLog(id));
    }

    private void ensureTemp(int w, int h) {
        if (tempFbo != 0 && tempW == w && tempH == h) return;
        if (tempFbo != 0) {
            GL30.glDeleteFramebuffers(tempFbo);
            GL11.glDeleteTextures(tempTex);
        }
        tempFbo = GL30.glGenFramebuffers();
        tempTex = GL11.glGenTextures();

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tempTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (FloatBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP_TO_EDGE);

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, tempFbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, tempTex, 0);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        tempW = w; tempH = h;
    }

    public void apply() {
        if (!initialized) init();

        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) return;

        Framebuffer fb = client.getFramebuffer();
        if (fb == null) return;

        int w = fb.textureWidth;
        int h = fb.textureHeight;
        if (w <= 0 || h <= 0) return;

        ensureTemp(w, h);

        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);

        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevFbo);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, tempFbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        GL11.glViewport(0, 0, w, h);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDisable(GL11.GL_BLEND);

        GL20.glUseProgram(program);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, tempTex);
        GL20.glUniform1i(samplerLoc, 0);
        GL20.glUniform2f(resolutionLoc, w, h);

        GL30.glBindVertexArray(vao);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 6);
        GL30.glBindVertexArray(0);

        GL20.glUseProgram(0);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_BLEND);
    }
          }
