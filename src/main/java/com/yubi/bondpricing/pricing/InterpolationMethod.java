package com.yubi.bondpricing.pricing;

/**
 * Supported yield-curve interpolation schemes.
 */
public enum InterpolationMethod {
    /**
     * Linear interpolation directly on spot rates r(t).
     */
    LINEAR,
    /**
     * Log-linear interpolation on discount factors, equivalent to linear interpolation on r(t) * t.
     */
    LOG_LINEAR
}
