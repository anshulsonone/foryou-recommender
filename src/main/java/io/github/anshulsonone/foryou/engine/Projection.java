package io.github.anshulsonone.foryou.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 2-D PCA (power iteration with deflation) so the demo can draw the embedding space. */
public final class Projection {

    private final double[] mean;
    private final double[][] components = new double[2][];

    public Projection(List<List<Double>> vectors) {
        int dim = vectors.get(0).size();
        mean = new double[dim];
        for (List<Double> v : vectors) for (int i = 0; i < dim; i++) mean[i] += v.get(i) / vectors.size();
        List<double[]> centred = new ArrayList<>();
        for (List<Double> v : vectors) {
            double[] c = new double[dim];
            for (int i = 0; i < dim; i++) c[i] = v.get(i) - mean[i];
            centred.add(c);
        }
        Random rng = new Random(1);
        for (int k = 0; k < 2; k++) {
            double[] w = new double[dim];
            for (int i = 0; i < dim; i++) w[i] = rng.nextGaussian();
            for (int iter = 0; iter < 200; iter++) {
                double[] next = new double[dim];
                for (double[] x : centred) {
                    double p = dot(x, w);
                    for (int i = 0; i < dim; i++) next[i] += p * x[i];
                }
                w = normalise(next);
            }
            components[k] = w;
            for (double[] x : centred) {
                double p = dot(x, w);
                for (int i = 0; i < dim; i++) x[i] -= p * w[i];
            }
        }
    }

    public double[] project(List<Double> v) {
        if (v == null || v.size() != mean.length) return null;
        double[] c = new double[mean.length];
        for (int i = 0; i < c.length; i++) c[i] = v.get(i) - mean[i];
        return new double[]{dot(c, components[0]), dot(c, components[1])};
    }

    private static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += a[i] * b[i];
        return s;
    }

    private static double[] normalise(double[] v) {
        double n = Math.sqrt(dot(v, v));
        if (n == 0) return v;
        for (int i = 0; i < v.length; i++) v[i] /= n;
        return v;
    }
}
