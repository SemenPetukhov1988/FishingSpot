package ru.semen.fishingspot.utils

import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CircleCrop
import ru.semen.fishingspot.R

/**
 * Универсальная загрузка аватарки.
 * Приоритет: 1. Прямой URL из модели -> 2. Кэш по ID -> 3. Заглушка
 */
fun ImageView.loadUserAvatar(avatarUrl: String?, userId: String?) {
    // Если есть прямой URL из новой базы — грузим сразу
    if (!avatarUrl.isNullOrEmpty()) {
        Glide.with(this)
            .load(avatarUrl)
            .transform(CircleCrop())
            .placeholder(R.drawable.fisherbl)
            .error(R.drawable.fisherbl)
            .into(this)
        return
    }

    // Если URL нет, пробуем старый добрый кэш по ID
    val cachedUrl = ProfileCache.getAvatar(userId ?: "")
    if (!cachedUrl.isNullOrEmpty()) {
        Glide.with(this)
            .load(cachedUrl)
            .transform(CircleCrop())
            .placeholder(R.drawable.fisherbl)
            .error(R.drawable.fisherbl)
            .into(this)
        return
    }

    // Если ничего нет — заглушка
    setImageResource(R.drawable.fisherbl)
}