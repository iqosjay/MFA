package lib.roy.android.ktv.navigation

import androidx.annotation.MainThread
import lib.roy.android.ktv.base.VirtualActivity
import lib.roy.android.ktv.widget.ActivityLayout

/** 每个页面实例只持有自己的导航凭据，迟到的回调不能关闭新页面。 */
@MainThread
class VirtualNavigator internal constructor(
  private val layout: ActivityLayout,
  private val source: Long
) {
  fun presentActivity(activity: VirtualActivity, sharedKey: String? = null, animated: Boolean = true): Boolean {
    return layout.presentActivity(source, activity, sharedKey, animated, replace = false)
  }

  fun replaceActivity(activity: VirtualActivity, animated: Boolean = true): Boolean {
    return layout.presentActivity(source, activity, null, animated, replace = true)
  }

  fun pop(result: Any? = null, animated: Boolean = true): Boolean {
    return layout.navigate(source, animated) {
      pop(source, result = result)
    }
  }
}
