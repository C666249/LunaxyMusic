package com.xingyu.music.data;

import java.util.Arrays;

/**
 * License-independent, lightweight offline PCM descriptor inspired by established MIR methods.
 * This code does NOT include or derive from Essentia source. Only trusted decoded mono PCM may
 * enter analyze(); platform metadata and artists alone can never produce a fake BPM.
 * It is an optional future input to a track-feature cache, NOT a stream interceptor.
 */
public final class LightweightAudioFeatures {
    public static final class Result {
        public final double rms, onsetDensity;
        /** NaN if no reliable beat periodicity can be established. */
        public final double bpm;
        public final String provenance;
        private Result(double rms, double onsetDensity, double bpm) {
            this.rms = rms; this.onsetDensity = onsetDensity; this.bpm = bpm;
            this.provenance = "analyzed-decoded-pcm";
        }
        public boolean hasReliableTempo() { return !Double.isNaN(bpm); }
    }
    private LightweightAudioFeatures() { }
    /** Input is decoded PCM16 from a lawful local file, NOT a URL or encrypted online stream. */
    public static Result analyze(short[] mono, int sampleRate) {
        if (mono == null || sampleRate < 8000 || sampleRate > 192000 || mono.length < sampleRate * 8L)
            return new Result(0d, 0d, Double.NaN);
        int hop = Math.max(160, sampleRate / 100); // approximately 10 ms for transient timing
        int bins = mono.length / hop;
        double[] energy = new double[bins];
        double powerTotal = 0d;
        for (int i=0;i<bins;i++) {
            double power=0d;
            int from=i*hop,to=Math.min(mono.length,from+hop);
            for(int j=from;j<to;j++) { double x=mono[j]/32768d; power+=x*x; }
            energy[i] = Math.sqrt(power / Math.max(1,to-from));
            powerTotal += power;
        }
        double rms = Math.sqrt(powerTotal / mono.length);
        double[] onsets = new double[bins];
        double mean=0d;
        for(int i=1;i<bins;i++) { onsets[i]=Math.max(0d,energy[i]-energy[i-1]); mean+=onsets[i]; }
        mean /= Math.max(1,bins-1);
        double variance=0d;
        for(int i=1;i<bins;i++) variance+=(onsets[i]-mean)*(onsets[i]-mean);
        double deviation=Math.sqrt(variance/Math.max(1,bins-1));
        double threshold=mean+deviation*1.1d;
        int count=0;
        for(int i=1;i<bins;i++) if(onsets[i]>threshold){count++; onsets[i]-=threshold;}else onsets[i]=0d;
        double duration=mono.length/(double)sampleRate;
        double density=count/duration;
        if(count<8 || rms < .006d) return new Result(rms,density,Double.NaN);
        int minLag=Math.max(1,(int)Math.floor(60d*sampleRate/(180d*hop)));
        int maxLag=Math.min(bins/2,(int)Math.ceil(60d*sampleRate/(65d*hop)));
        double peak=0d, best=0d; int bestLag=-1;
        for(int lag=minLag;lag<=maxLag;lag++) {
            double score=0d;
            for(int i=lag;i<bins;i++) score+=onsets[i]*onsets[i-lag];
            if(score>best){best=score;bestLag=lag;}
        }
        double self=0d;for(double v:onsets)self+=v*v;
        // Confidence checks intentionally strict: better unknown than a fabricated tempo.
        if(bestLag<1 || self<1e-6d || best/self<.14d) return new Result(rms,density,Double.NaN);
        double bpm=60d*sampleRate/(bestLag*hop);
        if(bpm<65d || bpm>181d)return new Result(rms,density,Double.NaN);
        return new Result(rms,density,bpm);
    }
}
