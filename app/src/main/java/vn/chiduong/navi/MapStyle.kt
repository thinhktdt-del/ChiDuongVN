package vn.chiduong.navi

/** Kiểu bản đồ vector đọc từ tệp PMTiles cục bộ (lược đồ Protomaps). */
object MapStyle {
    fun json(pmtilesPath: String): String = TEMPLATE.replace("__PATH__", pmtilesPath)


    private val TEMPLATE = """
{
 "version": 8,
 "name": "chiduong",
 "glyphs": "asset://glyphs/{fontstack}/{range}.pbf",
 "sources": {
  "pm": {"type": "vector", "url": "pmtiles://file://__PATH__", "attribution": "© OpenStreetMap contributors · Protomaps"}
 },
 "layers": [
  {"id": "bg", "type": "background", "paint": {"background-color": "#a9d3e6"}},
  {"id": "earth", "type": "fill", "source": "pm", "source-layer": "earth", "paint": {"fill-color": "#f2efe9"}},
  {"id": "landcover", "type": "fill", "source": "pm", "source-layer": "landcover", "paint": {"fill-color": "#d9e8c9", "fill-opacity": 0.7}},
  {"id": "landuse", "type": "fill", "source": "pm", "source-layer": "landuse", "paint": {"fill-color": ["match", ["get", "kind"], "park", "#cfe8c0", "forest", "#c3dfb0", "residential", "#ece8e0", "industrial", "#e6e0e6", "hospital", "#f3dcdc", "school", "#efe8d0", "#ebe7df"]}},
  {"id": "water", "type": "fill", "source": "pm", "source-layer": "water", "paint": {"fill-color": "#a9d3e6"}},
  {"id": "buildings", "type": "fill", "source": "pm", "source-layer": "buildings", "minzoom": 14, "paint": {"fill-color": "#dedad2", "fill-opacity": 0.85}},
  {"id": "road_path", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 14, "filter": ["==", ["get", "kind"], "path"], "paint": {"line-color": "#c9b8a8", "line-width": 1, "line-dasharray": [2, 2]}},
  {"id": "road_other", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 14, "filter": ["==", ["get", "kind"], "other"], "paint": {"line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 14, 0.8, 18, 6]}},
  {"id": "road_minor", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 12, "filter": ["==", ["get", "kind"], "minor_road"], "layout": {"line-cap": "round", "line-join": "round"}, "paint": {"line-color": "#ffffff", "line-width": ["interpolate", ["linear"], ["zoom"], 12, 0.6, 16, 4, 19, 14]}},
  {"id": "road_medium", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 9, "filter": ["==", ["get", "kind"], "medium_road"], "layout": {"line-cap": "round", "line-join": "round"}, "paint": {"line-color": "#fde9a2", "line-width": ["interpolate", ["linear"], ["zoom"], 9, 0.6, 14, 3.5, 19, 16]}},
  {"id": "road_major", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 6, "filter": ["==", ["get", "kind"], "major_road"], "layout": {"line-cap": "round", "line-join": "round"}, "paint": {"line-color": "#fcd28a", "line-width": ["interpolate", ["linear"], ["zoom"], 6, 0.6, 14, 4.5, 19, 18]}},
  {"id": "road_highway", "type": "line", "source": "pm", "source-layer": "roads", "minzoom": 4, "filter": ["==", ["get", "kind"], "highway"], "layout": {"line-cap": "round", "line-join": "round"}, "paint": {"line-color": "#f7a35c", "line-width": ["interpolate", ["linear"], ["zoom"], 4, 0.8, 14, 5.5, 19, 20]}},
  {"id": "road_label", "type": "symbol", "source": "pm", "source-layer": "roads", "minzoom": 14, "layout": {"symbol-placement": "line", "text-field": ["get", "name"], "text-font": ["NotoSansRegular"], "text-size": 11}, "paint": {"text-color": "#444444", "text-halo-color": "#ffffff", "text-halo-width": 1.5}},
  {"id": "place_region", "type": "symbol", "source": "pm", "source-layer": "places", "maxzoom": 8, "filter": ["==", ["get", "kind"], "region"], "layout": {"text-field": ["get", "name"], "text-font": ["NotoSansRegular"], "text-size": 12}, "paint": {"text-color": "#7a6f8a", "text-halo-color": "#ffffff", "text-halo-width": 1.2}},
  {"id": "place_locality", "type": "symbol", "source": "pm", "source-layer": "places", "minzoom": 5, "filter": ["==", ["get", "kind"], "locality"], "layout": {"text-field": ["get", "name"], "text-font": ["NotoSansRegular"], "text-size": ["interpolate", ["linear"], ["zoom"], 5, 11, 12, 15, 16, 18]}, "paint": {"text-color": "#222222", "text-halo-color": "#ffffff", "text-halo-width": 1.5}},
  {"id": "place_hood", "type": "symbol", "source": "pm", "source-layer": "places", "minzoom": 13, "filter": ["==", ["get", "kind"], "neighbourhood"], "layout": {"text-field": ["get", "name"], "text-font": ["NotoSansRegular"], "text-size": 12}, "paint": {"text-color": "#555555", "text-halo-color": "#ffffff", "text-halo-width": 1.2}}
 ]
}
""".trimIndent()
}
