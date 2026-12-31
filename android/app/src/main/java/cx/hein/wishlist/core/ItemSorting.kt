package cx.hein.wishlist.core

import java.text.Collator
import java.util.Locale

/** Same orderings as the web app (frontend/src/app/pages/shared-wishlist/sort-items.ts). */
enum class ItemSort(val label: TKey) {
  Newest(TKey.SharedSortNewest),
  Oldest(TKey.SharedSortOldest),
  Priority(TKey.SharedSortPriority),
  PriceAsc(TKey.SharedSortPriceAsc),
  PriceDesc(TKey.SharedSortPriceDesc),
  Title(TKey.SharedSortTitle),
}

enum class ItemFilter(val label: TKey, val emptyText: TKey) {
  All(TKey.SharedFilterAll, TKey.SharedEmptyAll),
  Open(TKey.SharedFilterOpen, TKey.SharedEmptyOpen),
  Bought(TKey.SharedFilterBought, TKey.SharedEmptyBought);

  fun includes(item: Item) = when (this) {
    All -> true
    Open -> !item.isFullyBought
    Bought -> item.isFullyBought
  }
}

/** With [boughtLast], fully bought wishes sink below everything still needed. */
fun List<Item>.sortedFor(sort: ItemSort, locale: Locale, boughtLast: Boolean): List<Item> {
  val newest = compareByDescending<Item> { it.createdAt }
  // Items without a price always go last, regardless of direction.
  val order: Comparator<Item> = when (sort) {
    ItemSort.Newest -> newest
    ItemSort.Oldest -> compareBy { it.createdAt }
    ItemSort.Priority -> compareByDescending<Item> { it.priority }.then(newest)
    ItemSort.PriceAsc -> compareBy<Item, Double?>(nullsLast()) { it.price }.then(newest)
    ItemSort.PriceDesc -> compareBy<Item, Double?>(nullsLast(reverseOrder())) { it.price }.then(newest)
    ItemSort.Title -> Collator.getInstance(locale).let { collator -> Comparator { a, b -> collator.compare(a.title, b.title) } }
  }
  return sortedWith(if (boughtLast) compareBy<Item> { it.isFullyBought }.then(order) else order)
}
