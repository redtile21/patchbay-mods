package dev.local.defaulttracks;

import bitwig.obf.fB;

/** The kinds of track the mod can create, and the Chain preset each one loads. */
enum Kind {
    INSTRUMENT("instrument", "Instrument", "Default Instrument Track", fB.sxw, true, true),
    AUDIO("audio", "Audio", "Default Audio Track", fB.PDZ, false, true),
    HYBRID("hybrid", "Hybrid", "Default Hybrid Track", fB.oUy, true, true);

    final String id;
    final String label;
    final String presetName;
    final fB type;
    /** An instrument or hybrid track gets the project's default instrument settings, as Bitwig's own creation does. */
    final boolean instrumentDefaults;
    /** Whether the mod registers an action for this kind. */
    final boolean exposed;

    Kind(String id, String label, String presetName, fB type, boolean instrumentDefaults, boolean exposed) {
        this.id = id;
        this.label = label;
        this.presetName = presetName;
        this.type = type;
        this.instrumentDefaults = instrumentDefaults;
        this.exposed = exposed;
    }
}
