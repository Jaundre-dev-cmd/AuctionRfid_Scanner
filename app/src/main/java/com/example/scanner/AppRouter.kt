package vet.buffalo.scanner

/**
 * Central navigation definition for the Scanner app.
 *
 * To add a new route:
 *   1. Add an entry to [AppSection] with a title.
 *   2. Add a composable branch inside [AppRouterContent] in MainActivity.
 *   3. (Optional) update [navigateBack] if it needs custom back behaviour.
 */

enum class AppSection(val title: String) {
    HOME(""),
    FARM_SELECTION("Assign Farm"),
    MEDICINE_TYPE_SELECTION(""),
    VACCINE_SELECTION(""),
    VACCINATION(""),
    WEIGHT_IN("Weight In"),
    COUNT("Count"),
    MY_SCANS("My Scans"),
    MY_PERSONS("My Animals"),
    ADD_TAG("Add Tag"),
    DOB("DOB"),
    GROUPS("Groups"),
    ADMINISTERED_BY("Info"),
    REMOTE_SCANNER("BLE Scanner"),
    LINK_PARENTS("Link Parents"),
    SETTINGS("Settings"),
    WEIGHT_SCALE("Link Scale");

    val showBackButton: Boolean get() = this != HOME
}

/**
 * Determines which section to navigate to when the user presses back.
 *
 * @param current             the section the user is currently viewing
 * @param addingFunctionToSession true when the user is mid-flow adding a function to an existing scan session
 * @return the section to navigate to, and whether [addingFunctionToSession] should be cleared
 */
fun navigateBack(
    current: AppSection,
    addingFunctionToSession: Boolean
): Pair<AppSection, Boolean> {
    if (addingFunctionToSession) {
        return AppSection.VACCINATION to false
    }
    return when (current) {
        AppSection.FARM_SELECTION -> AppSection.HOME to addingFunctionToSession
        AppSection.MEDICINE_TYPE_SELECTION -> AppSection.FARM_SELECTION to addingFunctionToSession
        AppSection.VACCINE_SELECTION -> AppSection.MEDICINE_TYPE_SELECTION to addingFunctionToSession
        AppSection.ADMINISTERED_BY   -> AppSection.VACCINE_SELECTION to addingFunctionToSession
        AppSection.WEIGHT_SCALE      -> AppSection.SETTINGS to addingFunctionToSession
        else -> AppSection.HOME to addingFunctionToSession
    }
}
