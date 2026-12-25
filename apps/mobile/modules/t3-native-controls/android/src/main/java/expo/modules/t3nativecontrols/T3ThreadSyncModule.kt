package expo.modules.t3nativecontrols

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.ReactContext
import com.facebook.react.jstasks.HeadlessJsTaskConfig
import com.facebook.react.jstasks.HeadlessJsTaskContext
import com.t3tools.sync.ThreadSyncService
import expo.modules.kotlin.functions.Coroutine
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.Deferred

class T3ThreadSyncModule : Module() {
  @Volatile
  private var threadSyncEnd: Deferred<Unit>? = null

  override fun definition() = ModuleDefinition {
    Name("T3ThreadSync")

    AsyncFunction("configureThreadSync") { title: String? ->
      appContext.reactContext?.let { ThreadSyncService.configure(it, title) }
    }.runOnQueue(Queues.MAIN)

    AsyncFunction("waitForThreadSyncEnd").Coroutine<Unit> {
      threadSyncEnd?.await()
      Unit
    }

    OnActivityEntersBackground {
      val context = appContext.reactContext as? ReactContext ?: return@OnActivityEntersBackground
      ThreadSyncService.start(context) { end ->
        // React Native pauses JS timers (including socket heartbeats) unless a task is running.
        threadSyncEnd = end
        HeadlessJsTaskContext.getInstance(context).startTask(
          HeadlessJsTaskConfig(
            "T3ThreadSync",
            Arguments.createMap(),
            ThreadSyncService.WINDOW_MS,
            true
          )
        )
      }
    }

    OnActivityEntersForeground {
      appContext.reactContext?.let { ThreadSyncService.stop(it) }
    }

    OnDestroy {
      appContext.reactContext?.let { ThreadSyncService.configure(it, null) }
    }
  }
}
