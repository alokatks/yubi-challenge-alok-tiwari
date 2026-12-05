# AI Bug Notes

Running log of real bugs, wrong assumptions, or failing tests encountered and fixed during development.

### [Phase 6] Inaccurate mental approximation in isoelastic demand test fixture
- **What broke:** `RiskAndElasticityTest.demandElasticityClassifiesElasticUnitAndInelasticCurves` failed because the fitted OLS point elasticity differed from `-1.5` by more than `1e-6`.
- **Root cause:** The hardcoded sample quantities (`1063.16420751` for `P=96`) were rounded/imprecise estimates of `1000000 * P^(-1.5)` rather than exact closed-form points.
- **Fix:** Replaced the fixture with exact rational square-power points (`P=64, 100, 144` for `E=-1.5` and `P=100, 400, 625` for `E=-0.5`), verifying log-log OLS point elasticity within `1e-12`.

### [Phase 4] Wrong 30/360 US assumption on Aug-31 to Feb-28 EOM periods
- **What broke:** `ScheduleGeneratorTest.regularSemiAnnualSchedulePreservesEomAndAdjustsHolidays` initially expected `totalCashFlows == 1120` on a `2025-02-28` to `2027-02-28` semi-annual EOM bond under `THIRTY_360_US`.
- **Root cause:** Under SIFMA `30/360 US`, `endDate` on Feb 28/29 is only promoted to day 30 when `startDate` is *also* the last day of February. Thus `2025-08-31 -> 2026-02-28` yields `178/360` years (not `0.5`), making total coupons `1000 * 0.06 * (180 + 178 + 180 + 178) / 360 = 119.333...` instead of `120`.
- **Fix:** Updated the `THIRTY_360_US` test expectation to the exact analytical `1119.333...` and added an `ACT_ACT_ICMA` check verifying exact `1120` across all EOM periods.

### [Phase 4] `DECIMAL128` addition rounding in `CashFlow.totalAmount()` broke exact Invariant 6 equality
- **What broke:** `totalCoupons.add(redemptionValue).compareTo(totalCashFlows)` returned `-1` (differing at the 31st decimal place) even though the same coupons and redemption were summed.
- **Root cause:** `couponAmount` (`29.6666...`, 34 significant digits) added to `1000` using `MathContext.DECIMAL128` rounded the combined 35-digit value to 34 digits, while `BigDecimal::add` without `MathContext` preserved all 32 fractional digits.
- **Fix:** Changed `CashFlow.totalAmount()` to exact `couponAmount.add(principalAmount)` (no `MathContext` truncation on addition), preserving algebraic associativity of sums.


