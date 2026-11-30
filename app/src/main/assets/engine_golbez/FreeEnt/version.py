MAJOR = 4
MINOR = 6
PATCH = 0
FORK = "open"

VERSION = (MAJOR, MINOR, PATCH, FORK)
NUMERIC_VERSION = (MAJOR, MINOR, PATCH)
VERSION_STR = f"{MAJOR}.{MINOR}.{PATCH}.{FORK}"
NUMERIC_VERSION_STR = f"{MAJOR}.{MINOR}.{PATCH}"

# User-facing in-game version label. Keep VERSION_STR unchanged so
# existing seed/flag mappings stay compatible.
DISPLAY_VERSION_STR = "4.6.0-Golbez"
