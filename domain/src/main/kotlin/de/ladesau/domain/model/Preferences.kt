package de.ladesau.domain.model

/** Deine Auswahl: was du brauchst, was du sehen willst und was wir zuerst empfehlen sollen. */
public data class Preferences(
    val need: ChargingNeed = ChargingNeed.DEFAULT,
    val operatorFilter: OperatorFilter = OperatorFilter.ALL,
    val preferredOperators: PreferredOperators = PreferredOperators.NONE,
)
