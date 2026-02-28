package com.qiuqiuqiu.weatherPredicate.manager

import com.qiuqiuqiu.weatherPredicate.model.CityCurrentWeather
import com.qiuqiuqiu.weatherPredicate.model.CityWeather
import com.qiuqiuqiu.weatherPredicate.model.provinceCapitals
import com.qiuqiuqiu.weatherPredicate.service.IQWeatherService
import jakarta.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

interface IMapWeatherManager {
    /** 获取省会城市的天气 */
    suspend fun getManualCitiesWeather(): List<CityWeather>

    suspend fun getMapCityWeather(longitude: Double, latitude: Double): CityCurrentWeather
}

class MapWeatherManager @Inject constructor(val weatherService: IQWeatherService) :
    IMapWeatherManager {

    // 缓存结构，key为城市id，value为Pair<CityWeather, 缓存时间戳>
    private val cache = ConcurrentHashMap<String, Pair<CityWeather, Long>>()//用以同时加载多个城市的天气，多线程同时读写缓存
    private val cacheDuration = 10 * 60 * 1000 // 10分钟，单位毫秒

    override suspend fun getManualCitiesWeather(): List<CityWeather> {
        val now = System.currentTimeMillis()
        return coroutineScope {//协程作用域
            val tasks =
                provinceCapitals.map { city ->
                    async {//协程并发加载
                        val cached = cache[city.id]
                        if (cached != null && now - cached.second < cacheDuration) {
                            cached.first
                        } else {
                            val weather = weatherService.getWeatherNow(city.id)
                            val cityWeather =
                                CityWeather(
                                    id = city.id,
                                    name = city.name,
                                    lat = city.lat,
                                    lon = city.lon,
                                    icon = weather.icon,
                                    text = weather.text
                                )
                            cache[city.id] = cityWeather to now
                            cityWeather
                        }
                    }
                }
            tasks.map { it.await() }
        }
    }

    override suspend fun getMapCityWeather(
        longitude: Double,
        latitude: Double
    ): CityCurrentWeather =// 并发调用两个 API：实时天气 + 实时空气质量
        coroutineScope {//
            val weatherNowTask = async { weatherService.getWeatherNow("$longitude,$latitude") }
            val airNowTask = async { weatherService.getAirCurrent(longitude, latitude) }

            CityCurrentWeather(weatherNowTask.await(), airNowTask.await().indexes.firstOrNull())
        }
}
