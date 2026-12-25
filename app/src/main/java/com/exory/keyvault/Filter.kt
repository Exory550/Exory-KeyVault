package com.exory.keyvault

/** Active list filter. At most one of favorites, a group, or a tag is on at a time. */
data class Filter(val group: String = "", val onlyFav: Boolean = false, val tag: String = "") {
    val isAll: Boolean get() = group.isEmpty() && !onlyFav && tag.isEmpty()

    fun toggleFav() = Filter(onlyFav = !onlyFav)
    fun toggleGroup(id: String) = Filter(group = if (group == id) "" else id)
    fun toggleTag(t: String) = Filter(tag = if (tag == t) "" else t)
}
