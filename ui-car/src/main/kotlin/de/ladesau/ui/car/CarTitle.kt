package de.ladesau.ui.car

import androidx.car.app.CarContext
import androidx.car.app.model.CarText
import androidx.car.app.versioning.CarAppApiLevels
import de.ladesau.domain.model.Station
import de.ladesau.presentation.Wording

/** Name einer Station in mehreren Längen. Android Auto nimmt die längste, die ganz in die Zeile passt. */
internal fun CarContext.titleOf(station: Station): CarText {
    val titles = Wording.titles(station)
    val text = CarText.Builder(titles.first())
    if (carAppApiLevel >= CarAppApiLevels.LEVEL_2) titles.drop(1).forEach(text::addVariant)
    return text.build()
}
