package ic2.port.transport;

/** Experimental upgrade settings. The ordinals are stored in the original NBT format. */
public record UpgradeRules(Rule meta, Rule energy, Nbt nbt) {
    public enum Mode { IGNORED, DIRECT, COMPARISON, RANGE }
    public enum Nbt { IGNORED, FUZZY, EXACT }
    public enum Operator {
        LESS_OR_EQUAL("<="), LESS("<"), GREATER(">"), GREATER_OR_EQUAL(">=");
        public final String symbol;
        Operator(String symbol) { this.symbol = symbol; }
        public boolean test(int left, int right) {
            return switch (this) {
                case LESS_OR_EQUAL -> left <= right;
                case LESS -> left < right;
                case GREATER -> left > right;
                case GREATER_OR_EQUAL -> left >= right;
            };
        }
        public boolean ascending() { return this == LESS || this == LESS_OR_EQUAL; }
        public Operator flipBoundary() {
            return switch (this) {
                case LESS_OR_EQUAL -> LESS;
                case LESS -> LESS_OR_EQUAL;
                case GREATER -> GREATER_OR_EQUAL;
                case GREATER_OR_EQUAL -> GREATER;
            };
        }
    }

    public record Rule(Mode mode, int normal, Operator normalComp, int extra, Operator extraComp) {
        public static final Rule OFF = new Rule(Mode.IGNORED, -1, Operator.LESS, -1, Operator.LESS);
        public Rule {
            if (normal < -1 || extra < -1) throw new IllegalArgumentException("Invalid numeric filter");
        }

        public boolean active() { return mode != Mode.IGNORED; }
        public boolean numeric() { return mode == Mode.COMPARISON || mode == Mode.RANGE; }
        public Rule withMode(Mode selected) { return new Rule(selected, normal, normalComp, extra, extraComp); }
        public Rule withNumber(boolean second, int n) {
            return new Rule(mode, second ? normal : n, normalComp, second ? n : extra, extraComp);
        }
        public Rule withOperator(Operator next) {
            var right = next.ascending() == extraComp.ascending() ? extraComp
                    : next.ascending() ? Operator.LESS : Operator.GREATER;
            return new Rule(mode, normal, next, extra, right);
        }
        public Rule flipExtra() { return new Rule(mode, normal, normalComp, extra, extraComp.flipBoundary()); }

        /** An unfinished range is saved as a single comparison, or a direct filter if empty. */
        public Rule saved() {
            if (!numeric()) return this;
            if (normal == -1) {
                if (mode == Mode.RANGE && extra >= 0)
                    return new Rule(Mode.COMPARISON, extra, extraComp, -1, Operator.LESS);
                return withMode(Mode.DIRECT);
            }
            return mode == Mode.RANGE && extra < 0 ? withMode(Mode.COMPARISON) : this;
        }
        public boolean permits(int value) {
            if (!numeric()) return true;
            // First inequality: literal op candidate. Second: candidate op literal.
            return normal >= 0 && normalComp.test(normal, value)
                    && (mode != Mode.RANGE || extra >= 0 && extraComp.test(value, extra));
        }
        boolean directMatch(int candidate, int sample) { return mode != Mode.DIRECT || candidate == sample; }
    }

    public static final UpgradeRules EMPTY = new UpgradeRules(Rule.OFF, Rule.OFF, Nbt.IGNORED);
    public static int perNeighbor(int count) { return count < 1 ? 0 : 1 << (2 * Math.min(4, count - 1)); }
    public static int toggleFace(int current, int selected) {
        if (selected < 1 || selected > 6) throw new IllegalArgumentException("Invalid face");
        return current == selected ? 0 : selected;
    }

    public static int parseNumber(String text) {
        if (text.isEmpty()) return -1;
        if (text.length() > 10 || text.chars().anyMatch(c -> c < '0' || c > '9'))
            throw new NumberFormatException("Expected nonnegative integer");
        return Integer.parseInt(text);
    }

    public boolean permits(int candidateMeta, int candidateEU) {
        return meta.permits(candidateMeta) && (!energy.active() || candidateEU >= 0 && energy.permits(candidateEU));
    }
    public boolean matches(int candidateMeta, int candidateEU, int sampleMeta, int sampleEU) {
        return permits(candidateMeta, candidateEU) && meta.directMatch(candidateMeta, sampleMeta)
                && energy.directMatch(candidateEU, sampleEU);
    }
    public boolean withoutSamples() { return meta.numeric() && energy.numeric(); }
}
