package com.liquid.gallery.glass

import kotlinx.coroutines.android.awaitFrame as androidAwaitFrame

suspend fun awaitFrame() { androidAwaitFrame() }
