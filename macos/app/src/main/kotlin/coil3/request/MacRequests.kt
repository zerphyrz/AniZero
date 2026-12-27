@file:JvmName("MacRequestsKt")

package coil3.request

import coil3.transform.CircleCropTransformation

@Suppress("UnusedParameter")
fun ImageRequest.Builder.transformations(vararg transformations: CircleCropTransformation) = this
