package com.xingyu.music.agent;

import java.util.ArrayList;
import java.util.List;

/** Pure-Java MFCC + delta feature extractor adapted from Operit's personal wake architecture. */
public final class PersonalWakeFeatureExtractor {
    public static final int SAMPLE_RATE = 16000;
    public static final int FRAME_SIZE = 400;
    public static final int HOP_SIZE = 160;
    public static final int FFT_SIZE = 512;
    public static final int MEL_BINS = 40;
    public static final int MFCC = 13;
    public static final int FEATURE_DIM = MFCC * 3;
    private static final int MAX_FRAMES = 64;
    private static final float EPS = 1e-10f;

    private PersonalWakeFeatureExtractor() { }

    public static float[] extract(short[] pcm, int size) {
        float[] wave = normalize(pcm, size);
        if (wave.length > SAMPLE_RATE * 2) {
            int start = (wave.length - SAMPLE_RATE * 2) / 2;
            float[] cut = new float[SAMPLE_RATE * 2];
            System.arraycopy(wave, start, cut, 0, cut.length);
            wave = cut;
        }
        List<float[]> frames = frame(wave);
        if (frames.isEmpty()) return new float[0];
        float[][] melWeights = melFilterBank();
        List<float[]> logMels = new ArrayList<>(frames.size());
        for (float[] f : frames) {
            float[] pre = preEmphasis(f, .97f);
            float[] windowed = hann(pre);
            float[] mag2 = fftMagSquared(windowed);
            float[] feats = new float[MEL_BINS];
            for (int m = 0; m < MEL_BINS; m++) {
                float sum = 0f;
                int n = Math.min(melWeights[m].length, mag2.length);
                for (int k = 0; k < n; k++) sum += melWeights[m][k] * mag2[k];
                feats[m] = (float)Math.log(Math.max(EPS, sum));
            }
            logMels.add(feats);
        }
        logMels = limitFrames(logMels);
        float[][] mfcc = computeMfcc(logMels);
        float[][] delta = delta(mfcc);
        float[][] delta2 = delta(delta);
        float[][] seq = new float[mfcc.length][FEATURE_DIM];
        for (int t = 0; t < mfcc.length; t++) {
            for (int i = 0; i < MFCC; i++) {
                seq[t][i] = mfcc[t][i];
                seq[t][MFCC + i] = delta[t][i];
                seq[t][MFCC * 2 + i] = delta2[t][i];
            }
        }
        cmvn(seq);
        float[] out = new float[seq.length * FEATURE_DIM];
        int p = 0;
        for (float[] row : seq) for (float v : row) out[p++] = v;
        return out;
    }

    private static float[] normalize(short[] pcm, int size) {
        if (pcm == null) return new float[0];
        int n = Math.max(0, Math.min(size, pcm.length));
        if (n == 0) return new float[0];
        float mean = 0f;
        for (int i = 0; i < n; i++) mean += pcm[i] / 32768f;
        mean /= n;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = pcm[i] / 32768f - mean;
        return out;
    }

    private static List<float[]> frame(float[] signal) {
        List<float[]> out = new ArrayList<>();
        for (int pos = 0; pos + FRAME_SIZE <= signal.length; pos += HOP_SIZE) {
            float[] f = new float[FRAME_SIZE];
            System.arraycopy(signal, pos, f, 0, FRAME_SIZE);
            out.add(f);
        }
        return out;
    }

    private static List<float[]> limitFrames(List<float[]> src) {
        if (src.size() <= MAX_FRAMES) return src;
        List<float[]> out = new ArrayList<>(MAX_FRAMES);
        int n = src.size();
        for (int t = 0; t < MAX_FRAMES; t++) {
            int start = (t * n) / MAX_FRAMES;
            int end = ((t + 1) * n) / MAX_FRAMES;
            int count = Math.max(1, end - start);
            float[] pooled = new float[MEL_BINS];
            for (int k = start; k < end; k++) {
                float[] row = src.get(k);
                for (int i = 0; i < MEL_BINS; i++) pooled[i] += row[i];
            }
            for (int i = 0; i < MEL_BINS; i++) pooled[i] /= count;
            out.add(pooled);
        }
        return out;
    }

    private static float[] preEmphasis(float[] frame, float coeff) {
        float[] out = new float[frame.length];
        float prev = 0f;
        for (int i = 0; i < frame.length; i++) {
            float x = frame[i]; out[i] = x - coeff * prev; prev = x;
        }
        return out;
    }

    private static float[] hann(float[] frame) {
        float[] out = new float[frame.length];
        int denom = Math.max(1, frame.length - 1);
        for (int i = 0; i < frame.length; i++) {
            float w = .5f * (1f - (float)Math.cos(2d * Math.PI * i / denom));
            out[i] = frame[i] * w;
        }
        return out;
    }

    private static float[] fftMagSquared(float[] frame) {
        float[] re = new float[FFT_SIZE];
        float[] im = new float[FFT_SIZE];
        System.arraycopy(frame, 0, re, 0, Math.min(frame.length, FFT_SIZE));
        fft(re, im);
        float[] out = new float[FFT_SIZE / 2 + 1];
        for (int i = 0; i < out.length; i++) out[i] = re[i] * re[i] + im[i] * im[i];
        return out;
    }

    private static void fft(float[] re, float[] im) {
        int n = re.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) { j ^= bit; bit >>= 1; }
            j ^= bit;
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2d * Math.PI / len;
            float wLenRe = (float)Math.cos(ang), wLenIm = (float)Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                float wr = 1f, wi = 0f;
                for (int k = 0; k < len / 2; k++) {
                    int b = i + k + len / 2;
                    float vr = re[b] * wr - im[b] * wi;
                    float vi = re[b] * wi + im[b] * wr;
                    float ur = re[i + k], ui = im[i + k];
                    re[i + k] = ur + vr; im[i + k] = ui + vi;
                    re[b] = ur - vr; im[b] = ui - vi;
                    float nwr = wr * wLenRe - wi * wLenIm;
                    wi = wr * wLenIm + wi * wLenRe; wr = nwr;
                }
            }
        }
    }

    private static float[][] melFilterBank() {
        int bins = FFT_SIZE / 2 + 1;
        float[][] weights = new float[MEL_BINS][bins];
        float melMin = hzToMel(20f), melMax = hzToMel(4000f);
        float[] points = new float[MEL_BINS + 2];
        int[] bin = new int[points.length];
        for (int i = 0; i < points.length; i++) {
            points[i] = melMin + (melMax - melMin) * i / (MEL_BINS + 1f);
            float hz = melToHz(points[i]);
            bin[i] = Math.max(0, Math.min(bins - 1, (int)((FFT_SIZE + 1) * hz / SAMPLE_RATE)));
        }
        for (int m = 1; m <= MEL_BINS; m++) {
            int left = bin[m - 1], center = bin[m], right = bin[m + 1];
            if (center == left || right == center) continue;
            for (int k = left; k < center; k++) weights[m - 1][k] = (k - left) / (float)(center - left);
            for (int k = center; k < right; k++) weights[m - 1][k] = (right - k) / (float)(right - center);
        }
        return weights;
    }

    private static float hzToMel(float hz) { return (float)(2595d * Math.log10(1d + hz / 700d)); }
    private static float melToHz(float mel) { return (float)(700d * (Math.pow(10d, mel / 2595d) - 1d)); }

    private static float[][] computeMfcc(List<float[]> logMels) {
        float[][] out = new float[logMels.size()][MFCC];
        for (int t = 0; t < logMels.size(); t++) {
            float[] x = logMels.get(t);
            for (int k = 0; k < MFCC; k++) {
                float sum = 0f;
                for (int i = 0; i < MEL_BINS; i++) sum += x[i] * (float)Math.cos(Math.PI * k * (i + .5d) / MEL_BINS);
                out[t][k] = sum;
            }
        }
        return out;
    }

    private static float[][] delta(float[][] x) {
        if (x.length == 0) return new float[0][0];
        float[][] out = new float[x.length][x[0].length];
        for (int t = 0; t < x.length; t++) {
            float[] prev = x[Math.max(0, t - 1)], next = x[Math.min(x.length - 1, t + 1)];
            for (int k = 0; k < x[0].length; k++) out[t][k] = (next[k] - prev[k]) * .5f;
        }
        return out;
    }

    private static void cmvn(float[][] x) {
        if (x.length == 0) return;
        int d = x[0].length;
        for (int k = 0; k < d; k++) {
            float mean = 0f;
            for (float[] row : x) mean += row[k];
            mean /= x.length;
            float variance = 0f;
            for (float[] row : x) { float diff = row[k] - mean; variance += diff * diff; }
            float std = (float)Math.sqrt(Math.max(EPS, variance / x.length));
            for (float[] row : x) row[k] = (row[k] - mean) / std;
        }
    }
}
