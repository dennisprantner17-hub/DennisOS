# DennisOS 5 functional verification
FunctionalTest uses a **synthetic** iCalendar and public test fixtures for Graz-center weather, warnings, ORF RSS/RDF, Lotto and EuroMillions. No actual personal calendars, contacts, images or tokens are required.
Compile sources with Android API 19 android.jar plus a real JVM org.json and XML Pull Parser implementation; run with the fixture directory as sole argument. EngineTest exercises the Schichtwerk shift calculations and reference dates.
The Android APK is separately built and verified using the matching DennisOS signing certificate. Frontlight, touch, actual E-Ink refresh and physical UI fit require the Tolino itself.
