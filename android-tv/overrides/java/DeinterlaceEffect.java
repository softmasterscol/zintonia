package com.softmasterscol.zintonia;

import android.content.Context;
import android.opengl.GLES20;

import androidx.media3.common.VideoFrameProcessingException;
import androidx.media3.common.util.GlProgram;
import androidx.media3.common.util.GlUtil;
import androidx.media3.common.util.Size;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BaseGlShaderProgram;
import androidx.media3.effect.GlEffect;
import androidx.media3.effect.GlShaderProgram;

/*
 * Filtro anti-rayas para canales entrelazados (TV de baja calidad, 480i / 576i), como el modo
 * "mezcla" (blend) de Kodi y VLC: cada línea se mezcla con la de arriba y la de abajo, así los dos
 * campos del entrelazado se funden y desaparecen las rayas horizontales. Corre en el procesador
 * gráfico de la caja, por eso casi no gasta.
 */
@UnstableApi
public final class DeinterlaceEffect implements GlEffect {

    @Override
    public GlShaderProgram toGlShaderProgram(Context context, boolean useHdr) throws VideoFrameProcessingException {
        return new Program(useHdr);
    }

    private static final String VERTEX =
        "attribute vec4 aFramePosition;\n"
        + "varying vec2 vTexSamplingCoord;\n"
        + "void main() {\n"
        + "  gl_Position = aFramePosition;\n"
        + "  vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);\n"
        + "}\n";

    private static final String FRAGMENT =
        "precision mediump float;\n"
        + "uniform sampler2D uTexSampler;\n"
        + "uniform float uTexelHeight;\n"
        + "varying vec2 vTexSamplingCoord;\n"
        + "void main() {\n"
        + "  vec2 c = vTexSamplingCoord;\n"
        + "  vec2 d = vec2(0.0, uTexelHeight);\n"
        + "  gl_FragColor = 0.25 * texture2D(uTexSampler, c - d)\n"
        + "    + 0.5 * texture2D(uTexSampler, c)\n"
        + "    + 0.25 * texture2D(uTexSampler, c + d);\n"
        + "}\n";

    private static final class Program extends BaseGlShaderProgram {
        private final GlProgram glProgram;
        private int height = 1;

        Program(boolean useHdr) throws VideoFrameProcessingException {
            super(useHdr, 1);
            try {
                glProgram = new GlProgram(VERTEX, FRAGMENT);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
            glProgram.setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(),
                GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE);
        }

        @Override
        public Size configure(int inputWidth, int inputHeight) {
            height = Math.max(1, inputHeight);
            return new Size(inputWidth, inputHeight);
        }

        @Override
        public void drawFrame(int inputTexId, long presentationTimeUs) throws VideoFrameProcessingException {
            try {
                glProgram.use();
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0);
                glProgram.setFloatUniform("uTexelHeight", 1f / height);
                glProgram.bindAttributesAndUniforms();
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e, presentationTimeUs);
            }
        }

        @Override
        public void release() throws VideoFrameProcessingException {
            super.release();
            try {
                glProgram.delete();
            } catch (GlUtil.GlException e) {
                throw new VideoFrameProcessingException(e);
            }
        }
    }
}
