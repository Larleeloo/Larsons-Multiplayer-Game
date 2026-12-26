package com.larsons.game.mp;

/**
 * How something goes from one moment to the next: rows of numbers, each for a moment, and what lies between them, flowing and never past either. What a weapon
 * does in a blow is written down like this: where it is, which way it points, how far whoever swings it leans.
 */
final class Course {

    private final double[][] rows, slopes;
    /** The moment of its last row. */
    final double lasts;

    /** Each row: its moment, then its numbers. */
    Course(double[]... rows) {
        this.rows = rows;
        int n = rows.length, m = rows[0].length;
        slopes = new double[n][m];
        lasts = rows[n - 1][0];
        for (int k = 1; k < m; k++) {
            for (int i = 1; i < n - 1; i++) {
                double a = steep(i - 1, k), b = steep(i, k);
                // (where it turns round it stands still for a moment)
                slopes[i][k] = a * b <= 0 ? 0 : 2 * a * b / (a + b);
            }
        }
    }

    private double steep(int i, int k) {
        return (rows[i + 1][k] - rows[i][k]) / (rows[i + 1][0] - rows[i][0]);
    }

    /** Its numbers at the moment {@code t}: {@code out[0]} is the first of them. */
    double[] at(double t, double[] out) {
        int n = rows.length, i = 0;
        while (i < n - 2 && t >= rows[i + 1][0]) i++;
        double[] a = rows[i], b = rows[i + 1];
        double long_ = b[0] - a[0], u = Math.max(0, Math.min(1, (t - a[0]) / long_)), u2 = u * u, u3 = u2 * u;
        double p = 2 * u3 - 3 * u2 + 1, q = u3 - 2 * u2 + u, r = 3 * u2 - 2 * u3, s = u3 - u2;
        for (int k = 1; k < a.length; k++) out[k - 1] = p * a[k] + q * long_ * slopes[i][k] + r * b[k] + s * long_ * slopes[i + 1][k];
        return out;
    }

    /** How many numbers there are in a row. */
    int wide() {
        return rows[0].length - 1;
    }
}
