package axiom.lite.app

import android.app.Application
import axiom.lite.app.core.Store
import axiom.lite.app.push.Notes

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.open(this)
        Notes.channels(this)
    }
}
