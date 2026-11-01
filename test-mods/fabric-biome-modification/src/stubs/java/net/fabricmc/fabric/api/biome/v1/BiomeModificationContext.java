package net.fabricmc.fabric.api.biome.v1;

/** Compile-time stand-in for Fabric API's {@code BiomeModificationContext}; never packaged. */
public interface BiomeModificationContext {

    WeatherContext getWeather();

    interface WeatherContext {
        void setTemperature(float temperature);
    }
}
