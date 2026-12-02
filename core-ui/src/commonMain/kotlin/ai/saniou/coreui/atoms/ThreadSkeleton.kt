package ai.saniou.coreui.atoms

import ai.saniou.coreui.foundation.threadRadius
import ai.saniou.coreui.widgets.rememberShimmerBrush
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shape family of a [ThreadSkeleton] placeholder. */
enum class ThreadSkeletonShape { Line, Block, Circle }

/**
 * Loading placeholder.
 *
 * [Line] defaults to 14dp high and full width, [Block] to 72dp, [Circle] to 40dp.
 * The shimmer brush is shared with `widgets/Shimmer.kt` and collapses to a flat
 * surface when `LocalThreadUiPreferences.reducedMotion` is enabled.
 */
@Composable
fun ThreadSkeleton(
    modifier: Modifier = Modifier,
    shape: ThreadSkeletonShape = ThreadSkeletonShape.Line,
    height: Dp? = null,
    width: Dp? = null,
    brush: Brush? = null,
) {
    val resolvedBrush = brush ?: rememberShimmerBrush()
    val base = when (shape) {
        ThreadSkeletonShape.Line -> modifier.height(height ?: 14.dp)
        ThreadSkeletonShape.Block -> modifier.height(height ?: 72.dp)
        ThreadSkeletonShape.Circle -> modifier.size(height ?: 40.dp)
    }
    val sized = if (width != null && shape != ThreadSkeletonShape.Circle) base.width(width) else base
    val clipShape = when (shape) {
        ThreadSkeletonShape.Line -> RoundedCornerShape(MaterialTheme.threadRadius.xs)
        ThreadSkeletonShape.Block -> MaterialTheme.threadRadius.cardShape()
        ThreadSkeletonShape.Circle -> CircleShape
    }
    Box(modifier = sized.clip(clipShape).background(resolvedBrush))
}
