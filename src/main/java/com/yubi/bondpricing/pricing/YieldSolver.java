package com.yubi.bondpricing.pricing;

import com.yubi.bondpricing.domain.Bond;
import com.yubi.bondpricing.domain.ConvergenceException;
import com.yubi.bondpricing.domain.MathContexts;
import com.yubi.bondpricing.domain.Yield;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Deterministic yield-to-maturity root solver using Newton-Raphson with analytic derivatives
 * and guaranteed bracketed Brent/bisection fallback.
 */
public final class YieldSolver {

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal THREE = BigDecimal.valueOf(3);
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private YieldSolver() {
    }

    public static YieldSolveResult solveFromCleanPrice(
            Bond bond,
            LocalDate settlementDate,
            BigDecimal targetCleanPrice,
            SolverConfig config) {
        Objects.requireNonNull(bond, "bond must not be null");
        Objects.requireNonNull(settlementDate, "settlementDate must not be null");
        Objects.requireNonNull(targetCleanPrice, "targetCleanPrice must not be null");
        Objects.requireNonNull(config, "config must not be null");

        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate);
        BigDecimal targetDirty = targetCleanPrice.add(schedule.getAccruedInterest());
        BigDecimal guess = bond.getTermSheet().isZeroCoupon()
                ? new BigDecimal("0.05")
                : bond.getTermSheet().getCouponRate();
        return solveFromDirtyPrice(schedule, targetDirty, guess, config);
    }

    public static YieldSolveResult solveFromDirtyPrice(
            Bond bond,
            LocalDate settlementDate,
            BigDecimal targetDirtyPrice,
            SolverConfig config) {
        DiscountSchedule schedule = DiscountSchedule.compile(bond, settlementDate);
        BigDecimal guess = bond.getTermSheet().isZeroCoupon()
                ? new BigDecimal("0.05")
                : bond.getTermSheet().getCouponRate();
        return solveFromDirtyPrice(schedule, targetDirtyPrice, guess, config);
    }

    public static YieldSolveResult solveFromDirtyPrice(
            DiscountSchedule schedule,
            BigDecimal targetDirtyPrice,
            BigDecimal initialGuess,
            SolverConfig config) {
        Objects.requireNonNull(schedule, "schedule must not be null");
        Objects.requireNonNull(targetDirtyPrice, "targetDirtyPrice must not be null");
        Objects.requireNonNull(config, "config must not be null");

        if (targetDirtyPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ConvergenceException(
                    "Target dirty price must be strictly positive for finite yield, got " + targetDirtyPrice);
        }

        int f = schedule.getCompoundingFrequency();
        BigDecimal domainLowerBound = BigDecimal.valueOf(-f);
        BigDecimal minSafeYield = domainLowerBound.add(new BigDecimal("1e-9"), MathContexts.DECIMAL128);
        BigDecimal y = clamp(initialGuess != null ? initialGuess : new BigDecimal("0.05"),
                minSafeYield, new BigDecimal("5.0"));

        BigDecimal tol = config.tolerance();
        BigDecimal priceScale = targetDirtyPrice.abs().max(BigDecimal.ONE);
        BigDecimal priceTol = tol.multiply(priceScale, MathContexts.DECIMAL128);

        BigDecimal yLo = null;
        BigDecimal gLo = null;
        BigDecimal yHi = null;
        BigDecimal gHi = null;

        int iterations = 0;
        int newtonLimit = Math.min(config.maxNewtonSteps(), config.maxIterations());

        while (iterations < newtonLimit) {
            iterations++;
            PriceResult res = BondPricer.price(schedule, Yield.ofDecimal(y));
            BigDecimal g = res.dirtyPrice().subtract(targetDirtyPrice, MathContexts.DECIMAL128);

            if (g.compareTo(BigDecimal.ZERO) > 0) {
                yLo = y;
                gLo = g;
            } else if (g.compareTo(BigDecimal.ZERO) < 0) {
                yHi = y;
                gHi = g;
            } else {
                return new YieldSolveResult(Yield.ofDecimal(y), iterations,
                        YieldSolveResult.SolverMethod.NEWTON_RAPHSON, BigDecimal.ZERO);
            }

            BigDecimal deriv = res.dPriceDYield();
            if (deriv.compareTo(BigDecimal.ZERO) == 0) {
                break;
            }
            BigDecimal step = g.divide(deriv, MathContexts.DECIMAL128);
            BigDecimal nextY = y.subtract(step, MathContexts.DECIMAL128);

            if (g.abs().compareTo(priceTol) <= 0 && step.abs().compareTo(tol) <= 0) {
                return new YieldSolveResult(Yield.ofDecimal(nextY), iterations,
                        YieldSolveResult.SolverMethod.NEWTON_RAPHSON, g);
            }

            boolean insideDomain = nextY.compareTo(domainLowerBound) > 0;
            boolean insideBracket = (yLo == null || nextY.compareTo(yLo) > 0)
                    && (yHi == null || nextY.compareTo(yHi) < 0);
            if (!insideDomain || !insideBracket) {
                break;
            }
            y = nextY;
        }

        // Guarantee bracket [yLo, yHi] with g(yLo) > 0 > g(yHi)
        BigDecimal probeLo = yLo != null ? yLo : y;
        while (yLo == null) {
            if (iterations >= config.maxIterations()) {
                throw new ConvergenceException("Exceeded maxIterations (" + config.maxIterations() + ") while bracketing lower yield");
            }
            iterations++;
            probeLo = probeLo.add(domainLowerBound, MathContexts.DECIMAL128).multiply(HALF, MathContexts.DECIMAL128);
            if (probeLo.compareTo(domainLowerBound) <= 0) {
                throw new ConvergenceException("Failed to bracket lower yield above -" + f);
            }
            BigDecimal g = evalObjective(schedule, probeLo, targetDirtyPrice);
            if (g.compareTo(BigDecimal.ZERO) >= 0) {
                yLo = probeLo;
                gLo = g;
            } else {
                yHi = probeLo;
                gHi = g;
            }
        }

        BigDecimal probeHi = yHi != null ? yHi : y.max(BigDecimal.ZERO);
        BigDecimal stepUp = new BigDecimal("0.1");
        while (yHi == null) {
            if (iterations >= config.maxIterations()) {
                throw new ConvergenceException("Exceeded maxIterations (" + config.maxIterations() + ") while bracketing upper yield");
            }
            iterations++;
            probeHi = probeHi.add(stepUp, MathContexts.DECIMAL128);
            stepUp = stepUp.multiply(TWO, MathContexts.DECIMAL128);
            BigDecimal g = evalObjective(schedule, probeHi, targetDirtyPrice);
            if (g.compareTo(BigDecimal.ZERO) <= 0) {
                yHi = probeHi;
                gHi = g;
            } else {
                yLo = probeHi;
                gLo = g;
            }
        }

        return brentSolve(schedule, targetDirtyPrice, yLo, gLo, yHi, gHi, tol, priceTol, iterations, config.maxIterations());
    }

    private static YieldSolveResult brentSolve(
            DiscountSchedule schedule,
            BigDecimal targetDirtyPrice,
            BigDecimal aInit,
            BigDecimal faInit,
            BigDecimal bInit,
            BigDecimal fbInit,
            BigDecimal tol,
            BigDecimal priceTol,
            int startIterations,
            int maxIterations) {

        BigDecimal a = aInit;
        BigDecimal fa = faInit;
        BigDecimal b = bInit;
        BigDecimal fb = fbInit;
        BigDecimal c = a;
        BigDecimal fc = fa;
        BigDecimal d = b.subtract(a, MathContexts.DECIMAL128);
        BigDecimal e = d;

        int iterations = startIterations;

        while (iterations < maxIterations) {
            if ((fb.compareTo(BigDecimal.ZERO) > 0 && fc.compareTo(BigDecimal.ZERO) > 0)
                    || (fb.compareTo(BigDecimal.ZERO) < 0 && fc.compareTo(BigDecimal.ZERO) < 0)) {
                c = a;
                fc = fa;
                d = b.subtract(a, MathContexts.DECIMAL128);
                e = d;
            }
            if (fc.abs().compareTo(fb.abs()) < 0) {
                a = b;
                b = c;
                c = a;
                fa = fb;
                fb = fc;
                fc = fa;
            }

            BigDecimal tol1 = tol.multiply(b.abs().max(BigDecimal.ONE), MathContexts.DECIMAL128);
            BigDecimal xm = c.subtract(b, MathContexts.DECIMAL128).multiply(HALF, MathContexts.DECIMAL128);
            if (xm.abs().compareTo(tol1) <= 0 || fb.compareTo(BigDecimal.ZERO) == 0 || fb.abs().compareTo(priceTol) <= 0) {
                return new YieldSolveResult(Yield.ofDecimal(b), iterations,
                        YieldSolveResult.SolverMethod.BRENT_FALLBACK, fb);
            }

            if (e.abs().compareTo(tol1) >= 0 && fa.abs().compareTo(fb.abs()) > 0) {
                BigDecimal s = fb.divide(fa, MathContexts.DECIMAL128);
                BigDecimal p;
                BigDecimal q;
                if (a.compareTo(c) == 0) {
                    p = TWO.multiply(xm, MathContexts.DECIMAL128).multiply(s, MathContexts.DECIMAL128);
                    q = BigDecimal.ONE.subtract(s, MathContexts.DECIMAL128);
                } else {
                    BigDecimal qRatio = fa.divide(fc, MathContexts.DECIMAL128);
                    BigDecimal rRatio = fb.divide(fc, MathContexts.DECIMAL128);
                    p = s.multiply(
                            TWO.multiply(xm, MathContexts.DECIMAL128)
                                    .multiply(qRatio, MathContexts.DECIMAL128)
                                    .multiply(qRatio.subtract(rRatio, MathContexts.DECIMAL128), MathContexts.DECIMAL128)
                                    .subtract(b.subtract(a, MathContexts.DECIMAL128)
                                            .multiply(rRatio.subtract(BigDecimal.ONE, MathContexts.DECIMAL128), MathContexts.DECIMAL128),
                                            MathContexts.DECIMAL128),
                            MathContexts.DECIMAL128);
                    q = qRatio.subtract(BigDecimal.ONE, MathContexts.DECIMAL128)
                            .multiply(rRatio.subtract(BigDecimal.ONE, MathContexts.DECIMAL128), MathContexts.DECIMAL128)
                            .multiply(s.subtract(BigDecimal.ONE, MathContexts.DECIMAL128), MathContexts.DECIMAL128);
                }
                if (p.compareTo(BigDecimal.ZERO) > 0) {
                    q = q.negate();
                } else {
                    p = p.negate();
                }
                BigDecimal cond1 = TWO.multiply(p, MathContexts.DECIMAL128);
                BigDecimal cond2 = THREE.multiply(xm, MathContexts.DECIMAL128)
                        .multiply(q, MathContexts.DECIMAL128)
                        .subtract(tol1.multiply(q, MathContexts.DECIMAL128).abs(), MathContexts.DECIMAL128);
                BigDecimal cond3 = e.multiply(q, MathContexts.DECIMAL128).abs();
                if (q.compareTo(BigDecimal.ZERO) != 0 && cond1.compareTo(cond2.min(cond3)) < 0) {
                    e = d;
                    d = p.divide(q, MathContexts.DECIMAL128);
                } else {
                    d = xm;
                    e = d;
                }
            } else {
                d = xm;
                e = d;
            }

            a = b;
            fa = fb;
            if (d.abs().compareTo(tol1) > 0) {
                b = b.add(d, MathContexts.DECIMAL128);
            } else {
                b = b.add(xm.signum() >= 0 ? tol1 : tol1.negate(), MathContexts.DECIMAL128);
            }
            iterations++;
            fb = evalObjective(schedule, b, targetDirtyPrice);
        }

        throw new ConvergenceException(
                "Yield solver failed to converge within " + maxIterations + " iterations (residual=" + fb + ")");
    }

    private static BigDecimal evalObjective(DiscountSchedule schedule, BigDecimal yield, BigDecimal targetDirtyPrice) {
        return BondPricer.price(schedule, Yield.ofDecimal(yield))
                .dirtyPrice()
                .subtract(targetDirtyPrice, MathContexts.DECIMAL128);
    }

    private static BigDecimal clamp(BigDecimal val, BigDecimal min, BigDecimal max) {
        if (val.compareTo(min) < 0) {
            return min;
        }
        if (val.compareTo(max) > 0) {
            return max;
        }
        return val;
    }
}
