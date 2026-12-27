package lib.roy.android.ktv.navigation

import androidx.annotation.MainThread
import lib.roy.android.ktv.base.VirtualActivity

/** A host can use the page animator's clock to move views shared by several pages. */
@MainThread
interface PageTransitionListener {
  /** Both pages are initialized. An incoming page may still be waiting for its shared element. */
  fun onPrepare(from: VirtualActivity, to: VirtualActivity, forward: Boolean, vertical: Boolean)

  /** Interpolated progress from zero to one, including on return. A forced finish can skip frames. */
  fun onProgress(fraction: Float)

  /** Also called on initial bind and instant changes, before the destination resumes or receives results. */
  fun onSettled(page: VirtualActivity)

  /** Release references to the outgoing host and its views before the stack can be reused. */
  fun onDetached()
}
