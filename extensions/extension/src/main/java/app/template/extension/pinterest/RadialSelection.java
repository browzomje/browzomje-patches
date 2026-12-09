package app.browzomje.extension.pinterest;

/** Resolve only the model supplied for this menu opening; never a cover or cached Pin. */
final class RadialSelection {
    private RadialSelection() {}

    static Object resolve(Object event, Object callback) {
        Object selected = model(event);
        // Native board menus deliberately supply no Pin callback.
        if (BoardSelection.isBoard(selected)) return selected;
        Object action = model(callback);
        if (accepted(action)) return action;
        return accepted(selected) ? selected : null;
    }

    private static boolean accepted(Object model) {
        return model != null && (BoardSelection.isBoard(model)
                || AdDetector.isCandidateModel(model.getClass()));
    }

    private static Object model(Object source) {
        if (source == null) return null;
        try {
            String name = source.getClass().getName();
            if (name.equals("esu") || name.equals("gcx")) {
                return source.getClass().getField("b").get(source);
            }
            // Both native event generations store the selected grid model in a.
            // On 14.46 a() returns its anchor View, while 14.47 a() returns the model.
            try {
                Object value = source.getClass().getField("a").get(source);
                if (accepted(value)) return value;
            } catch (ReflectiveOperationException unavailable) { }
            return source.getClass().getMethod("a").invoke(source);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }
}
