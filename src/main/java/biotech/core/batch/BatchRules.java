package biotech.core.batch;

/** Balance settings supplied by the active content pack. Percentages use whole numbers. */
public final class BatchRules {

    public final int baseParallel;
    public final int expandedParallel;
    public final int additivesPerBatch;
    public final int boostedDurationPercent;
    public final int organSavingPercent;
    public final int talentSavingPercent;
    public final int maxSavingPercent;

    public BatchRules(int baseParallel, int expandedParallel, int additivesPerBatch, int boostedDurationPercent,
        int organSavingPercent, int talentSavingPercent, int maxSavingPercent) {
        if (baseParallel < 1 || expandedParallel < baseParallel) {
            throw new IllegalArgumentException("Expected 1 <= baseParallel <= expandedParallel");
        }
        if (additivesPerBatch < 1) {
            throw new IllegalArgumentException("additivesPerBatch must be positive");
        }
        if (boostedDurationPercent < 1 || boostedDurationPercent > 100) {
            throw new IllegalArgumentException("boostedDurationPercent must be in [1, 100]");
        }
        if (organSavingPercent < 0 || organSavingPercent > 100
            || talentSavingPercent < 0
            || talentSavingPercent > 100
            || maxSavingPercent < 0
            || maxSavingPercent > 100) {
            throw new IllegalArgumentException("Power savings must be in [0, 100]");
        }
        this.baseParallel = baseParallel;
        this.expandedParallel = expandedParallel;
        this.additivesPerBatch = additivesPerBatch;
        this.boostedDurationPercent = boostedDurationPercent;
        this.organSavingPercent = organSavingPercent;
        this.talentSavingPercent = talentSavingPercent;
        this.maxSavingPercent = maxSavingPercent;
    }
}
