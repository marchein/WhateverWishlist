package cx.hein.wishlist.core

import java.text.NumberFormat
import java.util.Locale

/** Accepts "12,99", "12.99", "1.234,56" and "1,234.56". */
object PriceParser {
  fun parse(text: String): Double? {
    var value = text.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' }
      .trim { it !in "0123456789.,-" }
    val comma = value.lastIndexOf(',')
    val dot = value.lastIndexOf('.')
    value = when {
      comma >= 0 && dot >= 0 && comma > dot -> value.replace(".", "").replace(',', '.')
      comma >= 0 && dot >= 0 -> value.replace(",", "")
      else -> value.replace(',', '.')
    }
    return value.toDoubleOrNull()?.takeIf(Double::isFinite)
  }

  fun format(price: Double?, locale: Locale): String {
    if (price == null) return ""
    val digits = if (price % 1.0 == 0.0) 0 else 2
    return NumberFormat.getNumberInstance(locale).apply {
      isGroupingUsed = false
      minimumFractionDigits = digits
      maximumFractionDigits = digits
    }.format(price)
  }
}
