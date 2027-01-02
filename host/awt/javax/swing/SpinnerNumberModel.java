package javax.swing;

import java.util.Objects;

/** Android shim of javax.swing.SpinnerNumberModel: a number, which the steps do not take past its limits. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class SpinnerNumberModel extends AbstractSpinnerModel {
    private Number value, step;
    private Comparable minimum, maximum;

    public SpinnerNumberModel() { this(Integer.valueOf(0), null, null, Integer.valueOf(1)); }
    public SpinnerNumberModel(int value, int minimum, int maximum, int step) { this(Integer.valueOf(value), Integer.valueOf(minimum), Integer.valueOf(maximum), Integer.valueOf(step)); }
    public SpinnerNumberModel(double value, double minimum, double maximum, double step) { this(Double.valueOf(value), Double.valueOf(minimum), Double.valueOf(maximum), Double.valueOf(step)); }
    public SpinnerNumberModel(Number value, Comparable minimum, Comparable maximum, Number step) {
        if (value == null || step == null) throw new IllegalArgumentException("value and stepSize must be non-null");
        if (minimum != null && minimum.compareTo(value) > 0 || maximum != null && maximum.compareTo(value) < 0) throw new IllegalArgumentException("(minimum <= value <= maximum) is false");
        this.value = value;
        this.minimum = minimum;
        this.maximum = maximum;
        this.step = step;
    }

    @Override public Object getValue() { return value; }
    public Number getNumber() { return value; }
    @Override public void setValue(Object o) {
        if (!(o instanceof Number)) throw new IllegalArgumentException("illegal value");
        if (o.equals(value)) return;
        value = (Number) o;
        fireStateChanged();
    }
    public Comparable getMinimum() { return minimum; }
    public void setMinimum(Comparable m) { if (!Objects.equals(m, minimum)) { minimum = m; fireStateChanged(); } }
    public Comparable getMaximum() { return maximum; }
    public void setMaximum(Comparable m) { if (!Objects.equals(m, maximum)) { maximum = m; fireStateChanged(); } }
    public Number getStepSize() { return step; }
    public void setStepSize(Number s) {
        if (s == null) throw new IllegalArgumentException("null stepSize");
        if (!s.equals(step)) { step = s; fireStateChanged(); }
    }

    @Override public Object getNextValue() { return stepped(1); }
    @Override public Object getPreviousValue() { return stepped(-1); }
    private Number stepped(int way) {
        Number to;
        if (value instanceof Double || value instanceof Float) {
            double d = value.doubleValue() + step.doubleValue() * way;
            to = value instanceof Double ? (Number) Double.valueOf(d) : Float.valueOf((float) d);
        } else {
            long l = value.longValue() + step.longValue() * way;
            to = value instanceof Long ? (Number) Long.valueOf(l) : value instanceof Integer ? (Number) Integer.valueOf((int) l)
                : value instanceof Short ? (Number) Short.valueOf((short) l) : Byte.valueOf((byte) l);
        }
        return maximum != null && maximum.compareTo(to) < 0 || minimum != null && minimum.compareTo(to) > 0 ? null : to;
    }
}
