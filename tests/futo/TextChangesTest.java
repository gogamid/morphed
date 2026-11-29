package app.gogamid.morphed.extension.futo;

/** Run with javac alongside TextChanges.java, then run this class with java. */
public final class TextChangesTest {
    private static void roundTrip(String original, String edited, boolean expectChanges) {
        StringBuilder before = new StringBuilder(), after = new StringBuilder();
        boolean changed = false;
        for (TextChanges.Part part : TextChanges.diff(original, edited)) {
            if (part.kind != TextChanges.ADDED) before.append(part.text);
            if (part.kind != TextChanges.REMOVED) after.append(part.text);
            changed |= part.kind != TextChanges.SAME;
        }
        if (!original.contentEquals(before) || !edited.contentEquals(after) || changed != expectChanges) {
            throw new AssertionError("Diff reconstruction failed");
        }
    }

    public static void main(String[] args) {
        roundTrip("He go home.\n", "He goes home.\n", true);
        roundTrip("Schön! 👋", "Schön! 👋", false);
        roundTrip("Ärger 👨‍👩‍👧", "Ärger 😃", true);
        roundTrip("", "New.", true);
        roundTrip("Delete.", "", true);
        roundTrip("one two ".repeat(1_000), "three four ".repeat(1_000), true);
        String letter = "Guten Tag,\n\n"
                + "Wir möchten die abgeschlossenen Reparaturarbeiten dokumentieren. "
                + "Bitte senden Sie uns dafür aktuelle Fotos des betroffenen Heizkörpers.\n\n"
                + "So können wir den Zustand prüfen und festhalten, ob weitere Arbeiten nötig sind. "
                + "Falls Sie Fragen haben, melden Sie sich gerne bei uns.\n\n"
                + "Vielen Dank für Ihre Unterstützung und freundliche Grüße\nIhre Hausverwaltung";
        roundTrip(letter, letter.replace("dafür aktuelle Fotos", "bitte ein paar aktuelle Fotos")
                .replace("melden Sie sich gerne", "wenden Sie sich gerne"), true);
    }
}
