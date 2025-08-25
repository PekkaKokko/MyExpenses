package org.totschnig.myexpenses.assets

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import org.json.JSONObject
import org.totschnig.myexpenses.R
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AssetTrackerActivity : AppCompatActivity() {

    private lateinit var etSilverOz: EditText
    private lateinit var etGoldOz: EditText
    private lateinit var tvSilverSpot: TextView
    private lateinit var tvGoldSpot: TextView
    private lateinit var tvSilverValue: TextView
    private lateinit var tvGoldValue: TextView
    private lateinit var tvUpdated: TextView
    private lateinit var btnRefresh: Button

    private val money = NumberFormat.getCurrencyInstance(Locale.US)

    // Saved in SharedPreferences
    private val prefs by lazy { getSharedPreferences("asset_tracker", MODE_PRIVATE) }

    // Latest fetched prices (USD per troy ounce)
    private var silverSpot: Double? = null
    private var goldSpot: Double? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_asset_tracker)

        etSilverOz = findViewById(R.id.et_silver_oz)
        etGoldOz = findViewById(R.id.et_gold_oz)
        tvSilverSpot = findViewById(R.id.tv_silver_spot)
        tvGoldSpot = findViewById(R.id.tv_gold_spot)
        tvSilverValue = findViewById(R.id.tv_silver_value)
        tvGoldValue = findViewById(R.id.tv_gold_value)
        tvUpdated = findViewById(R.id.tv_updated)
        btnRefresh = findViewById(R.id.btn_refresh)

        // Load saved holdings
        etSilverOz.setText(prefs.getString("silver_oz", "") ?: "")
        etGoldOz.setText(prefs.getString("gold_oz", "") ?: "")

        // Save-on-typing
        val saver = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                prefs.edit()
                    .putString("silver_oz", etSilverOz.text.toString())
                    .putString("gold_oz", etGoldOz.text.toString())
                    .apply()
                updateComputedValues()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etSilverOz.addTextChangedListener(saver)
        etGoldOz.addTextChangedListener(saver)

        btnRefresh.setOnClickListener {
            // Save and refresh now
            prefs.edit()
                .putString("silver_oz", etSilverOz.text.toString())
                .putString("gold_oz", etGoldOz.text.toString())
                .apply()
            fetchSpotPrices()
        }
    }

    override fun onResume() {
        super.onResume()
        fetchSpotPrices() // auto refresh whenever you open the screen
    }

    private fun fetchSpotPrices() {
        // Yahoo Finance JSON for Silver (SI=F) and Gold (GC=F)
        val url =
            "https://query1.finance.yahoo.com/v7/finance/quote?symbols=SI=F,GC=F"

        lifecycleScope.launch {
            val (silver, gold, updatedText) = withContext(Dispatchers.IO) {
                try {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.inputStream.bufferedReader().use(BufferedReader::readText)
                        .let { body ->
                            val json = JSONObject(body)
                            val results = json.getJSONObject("quoteResponse")
                                .getJSONArray("result")
                            var s: Double? = null
                            var g: Double? = null
                            var ts: Long? = null

                            for (i in 0 until results.length()) {
                                val o = results.getJSONObject(i)
                                val symbol = o.optString("symbol")
                                val price = o.optDouble("regularMarketPrice", Double.NaN)
                                val time = o.optLong("regularMarketTime", 0L)
                                if (!price.isNaN()) {
                                    when (symbol) {
                                        "SI=F" -> s = price
                                        "GC=F" -> g = price
                                    }
                                }
                                if (time > 0L) ts = (ts ?: 0L).coerceAtLeast(time)
                            }
                            val updated = ts?.let {
                                val secs = System.currentTimeMillis() / 1000 - it
                                when {
                                    secs < 90 -> "Just now"
                                    secs < 3600 -> "${secs / 60} min ago"
                                    else -> "${secs / 3600} h ago"
                                }
                            } ?: "Updated"
                            Triple(s, g, updated)
                        }
                } catch (e: Exception) {
                    Triple(null, null, "Offline")
                }
            }

            silverSpot = silver
            goldSpot = gold
            tvSilverSpot.text = "Spot: " + (silver?.let { money.format(it) } ?: "—") + " / oz"
            tvGoldSpot.text = "Spot: " + (gold?.let { money.format(it) } ?: "—") + " / oz"
            tvUpdated.text = "Last updated: $updatedText"
            updateComputedValues()
        }
    }

    private fun updateComputedValues() {
        val silverOz = etSilverOz.text.toString().toDoubleOrNull() ?: 0.0
        val goldOz = etGoldOz.text.toString().toDoubleOrNull() ?: 0.0

        val silverVal = silverSpot?.let { money.format(it * silverOz) } ?: "—"
        val goldVal = goldSpot?.let { money.format(it * goldOz) } ?: "—"

        tvSilverValue.text = "Value: $silverVal"
        tvGoldValue.text = "Value: $goldVal"
    }
}