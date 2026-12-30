package cloud.valetudo.companion

import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread


class MainActivity : AppCompatActivity() {
    private val logTag = "cloud.valetudo"

    private var mNsdManager : NsdManager? = null
    // What the list shows: saved robots first, then discovered ones that aren't saved.
    private var mValetudoInstances = ArrayList<DiscoveredValetudoInstance>()
    private val mDiscovered = ArrayList<DiscoveredValetudoInstance>()
    private var mSaved = emptyList<SavedRobot>()
    private val mStatus = HashMap<String, RobotStatus>()
    private val mProbes = HashMap<String, Job>()
    private lateinit var mItemsAdapter: DiscoveredValetudoInstancesAdapter
    private val resolveSemaphore = Semaphore(1)


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        toolbar.applyStatusBarTopInset()
        setSupportActionBar(toolbar)

        findViewById<FloatingActionButton>(R.id.enterProvisioningActivityButton)
            .applySystemBarBottomMarginInset()

        mItemsAdapter = DiscoveredValetudoInstancesAdapter(this, R.layout.discovered_instance_list_item_layout, mValetudoInstances)
        mSaved = SavedRobots.load(this)

        setupUIEventHandlers()
        enableEgg()
        startDiscovery()
    }

    override fun onStart() {
        super.onStart()
        mSaved.forEach { probe(it) }
        rebuildList()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val inflater: MenuInflater = menuInflater
        inflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_add_by_address -> {
                showAddByAddressDialog()
                true
            }
            R.id.action_help -> {
                val builder: AlertDialog.Builder = AlertDialog.Builder(this)
                builder.setTitle(R.string.help_dialog_title)
                builder.setMessage(R.string.help_dialog_content)
                builder.setPositiveButton(R.string.dialog_action_ok, null)

                val alert: AlertDialog = builder.create()
                alert.show()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }


    private fun setupUIEventHandlers() {
        val discoveredList = findViewById<ListView>(R.id.discovered_list)
        val provisionButton = findViewById<FloatingActionButton>(R.id.enterProvisioningActivityButton)

        discoveredList.adapter = mItemsAdapter


        discoveredList.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            RobotWebViewActivity.open(this, mValetudoInstances[position].url)
        }

        discoveredList.onItemLongClickListener =
            AdapterView.OnItemLongClickListener { _, _, position, _ ->
                showRobotActions(mValetudoInstances[position])
                true
            }


        provisionButton.setOnClickListener {
            val provisioningIntent = Intent(this, ProvisioningWizardPageOneActivity::class.java)

            startActivity(provisioningIntent)
        }
    }

    private fun startDiscovery() {
        mNsdManager = (getSystemService(Context.NSD_SERVICE) as NsdManager)

        mNsdManager!!.discoverServices("_valetudo._tcp.", NsdManager.PROTOCOL_DNS_SD, object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Log.d(logTag, "Start service discovery failed with error code $errorCode")
            }

            override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {
                Log.d(logTag, "Stop service discovery failed with error code $errorCode")
            }

            override fun onDiscoveryStarted(serviceType: String?) {
                Log.d(logTag, "Service discovery started")
            }

            override fun onDiscoveryStopped(serviceType: String?) {
                Log.d(logTag, "Service discovery stopped successfully")
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                Log.d(logTag, "Service discovery success $serviceInfo")

                if (serviceInfo != null) {
                    tryResolve(serviceInfo)
                } else {
                    Log.d(logTag, "ServiceInfo is null")
                }

            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo?) {
                Log.d(logTag, "Service lost $serviceInfo")
                /*
                    It shall be noted that this is useless because there's no way to find out
                    which service the serviceInfo belongs to since there's no unique ID or similar

                    Because of that, we'll just keep results indefinitely and check if they already
                    exist on adding a new one in which case we'll replace the old one based on
                    the unique system ID provided by Valetudo in the id TXT record
                 */
            }
        })
    }


    private fun addDiscoveredDevice(newInstance: DiscoveredValetudoInstance) {
        runOnUiThread {
            val idx = mDiscovered.indexOfFirst { it.id == newInstance.id }

            if (idx > -1) {
                mDiscovered[idx] = newInstance
            } else {
                mDiscovered.add(newInstance)
            }

            mDiscovered.sortBy { it.id }

            rebuildList()
        }
    }

    private fun tryResolve(serviceInfo: NsdServiceInfo) {
        thread {
            resolveSemaphore.acquire()

            mNsdManager!!.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) {
                    resolveSemaphore.release()

                    Log.d(logTag, "Service resolve failed $serviceInfo Error Code: $errorCode")
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo?) {
                    resolveSemaphore.release()

                    Log.d(logTag, "Service resolve success $serviceInfo")

                    val serviceName = serviceInfo!!.serviceName ?: ""
                    val id = serviceInfo.attributes["id"]

                    val manufacturer = String(serviceInfo.attributes["manufacturer"] ?: byteArrayOf())
                    val model = String(serviceInfo.attributes["model"] ?: byteArrayOf())
                    val version = String(serviceInfo.attributes["version"] ?: byteArrayOf())
                    val name = String(serviceInfo.attributes["name"] ?: byteArrayOf())
                    val hostAddress = serviceInfo.host!!.hostAddress


                    if(id != null) {
                        addDiscoveredDevice(DiscoveredValetudoInstance(
                            String(id),
                            model,
                            manufacturer,
                            version,
                            hostAddress ?: "",
                            serviceName,
                            name
                        ))
                    }

                }
            })
        }
    }

    /** Must run on the UI thread. */
    private fun rebuildList() {
        val saved = mSaved.map { it.toInstance(mStatus[it.baseUrl] ?: RobotStatus.CHECKING) }
        // A saved robot hides its mDNS twin only while it answers at its saved address,
        // e.g. at home with the VPN off the discovered LAN address still shows.
        val savedIds = saved
            .filter { it.status == RobotStatus.ONLINE || it.status == RobotStatus.LOGIN_REQUIRED }
            .mapNotNull { it.id.lowercase().ifEmpty { null } }
            .toSet()

        mValetudoInstances.clear()
        mValetudoInstances.addAll(saved + mDiscovered.filter { it.id.lowercase() !in savedIds })
        mItemsAdapter.notifyDataSetChanged()

        val found = mValetudoInstances.isNotEmpty()
        findViewById<TextView>(R.id.main_text).setText(
            if (found) R.string.found_devices else R.string.discovering_valetudo_instances
        )
        findViewById<TextView>(R.id.help_text).visibility = if (found) View.GONE else View.VISIBLE
    }

    /** Keeps showing the last known status until the robot answers. */
    private fun probe(robot: SavedRobot) {
        mProbes[robot.baseUrl]?.cancel()
        mProbes[robot.baseUrl] = lifecycleScope.launch {
            val (status, reported) = withContext(Dispatchers.IO) { SavedRobots.probe(robot) }
            mStatus[robot.baseUrl] = status
            // Merge into the entry as it is now: it may have been removed or renamed meanwhile.
            val current = mSaved.find { it.baseUrl == robot.baseUrl }
            val merged = current?.copy(name = reported.name, id = reported.id, version = reported.version)
            if (merged != null && merged != current) {
                mSaved = SavedRobots.put(this@MainActivity, merged)
            }
            rebuildList()
        }
    }

    private fun showAddByAddressDialog() {
        val form = layoutInflater.inflate(R.layout.dialog_add_address, null)

        AlertDialog.Builder(this)
            .setTitle(R.string.add_by_address)
            .setMessage(R.string.add_by_address_message)
            .setView(form)
            .setPositiveButton(R.string.dialog_action_ok) { _, _ ->
                saveAddress(form.findViewById<EditText>(R.id.address).text.toString())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun saveAddress(input: String, name: String = "", id: String = "") {
        val url = SavedRobots.normalize(input)
        if (url == null) {
            Toast.makeText(this, R.string.add_by_address_invalid, Toast.LENGTH_LONG).show()
            return
        }
        val robot = SavedRobot(url, name, id)
        mSaved = SavedRobots.put(this, robot)
        mStatus.remove(url)
        rebuildList()
        probe(robot)
        Toast.makeText(this, getString(R.string.add_by_address_saved, url), Toast.LENGTH_SHORT).show()
    }

    private fun showRobotActions(instance: DiscoveredValetudoInstance) {
        val saved = instance.savedUrl
        val actions = listOf(
            R.string.action_open_in_browser to { openExternally(instance.url.toUri()) },
            if (saved != null) {
                R.string.action_remove to {
                    mProbes.remove(saved)?.cancel()
                    mSaved = SavedRobots.remove(this, saved)
                    mStatus.remove(saved)
                    rebuildList()
                }
            } else {
                R.string.action_save_address to { saveAddress(instance.url, instance.displayName, instance.id) }
            }
        )

        AlertDialog.Builder(this)
            .setTitle(instance.displayName)
            .setItems(actions.map { getString(it.first) }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun enableEgg() {
        val icon = findViewById<ImageView>(R.id.valetudo_logo)
        var iconClicks = 0

        if ((1..100).random() == 42) {
            icon.setImageResource(R.drawable.ic_valetudog)
        }

        icon.setOnClickListener {
            if (iconClicks == 9) {
                icon.setImageResource(R.drawable.ic_valetudog)
            } else {
                iconClicks++
            }
        }
    }
}