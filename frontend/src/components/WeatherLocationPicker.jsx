import { useEffect, useRef, useState } from 'react'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import styles from './WeatherLocationPicker.module.css'

const pinIcon = L.divIcon({
  className: styles.pinIcon,
  html: '<span></span>',
  iconSize: [20, 20],
  iconAnchor: [10, 20],
})

function roundCoordinate(value) {
  return Number(value.toFixed(5))
}

export function WeatherLocationPicker({ location, onLocationChange, onReset }) {
  const [gpsStatus, setGpsStatus] = useState('')
  const mapElementRef = useRef(null)
  const mapRef = useRef(null)
  const markerRef = useRef(null)
  const onLocationChangeRef = useRef(onLocationChange)
  onLocationChangeRef.current = onLocationChange

  useEffect(() => {
    if (!mapElementRef.current) return undefined

    const map = L.map(mapElementRef.current, { scrollWheelZoom: true })
      .setView([location.latitude, location.longitude], 11)
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
      attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
    }).addTo(map)

    const marker = L.marker([location.latitude, location.longitude], {
      icon: pinIcon,
      draggable: true,
    }).addTo(map)
    map.on('click', event => {
      onLocationChangeRef.current({
        latitude: roundCoordinate(event.latlng.lat),
        longitude: roundCoordinate(event.latlng.lng),
      })
    })
    marker.on('dragend', event => {
      const point = event.target.getLatLng()
      onLocationChangeRef.current({
        latitude: roundCoordinate(point.lat),
        longitude: roundCoordinate(point.lng),
      })
    })
    mapRef.current = map
    markerRef.current = marker

    return () => {
      map.remove()
      mapRef.current = null
      markerRef.current = null
    }
  }, [])

  useEffect(() => {
    if (!mapRef.current || !markerRef.current) return
    const position = [location.latitude, location.longitude]
    mapRef.current.setView(position, mapRef.current.getZoom(), { animate: false })
    markerRef.current.setLatLng(position)
  }, [location.latitude, location.longitude])

  function useGpsLocation() {
    if (!navigator.geolocation) {
      setGpsStatus('This browser does not support location access.')
      return
    }

    setGpsStatus('Finding your location…')
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        onLocationChange({
          latitude: roundCoordinate(coords.latitude),
          longitude: roundCoordinate(coords.longitude),
        })
        setGpsStatus('')
      },
      error => {
        setGpsStatus(error.code === 1
          ? 'Location permission was denied.'
          : `Could not get your location: ${error.message}`)
      },
      { enableHighAccuracy: true, timeout: 10_000, maximumAge: 60_000 }
    )
  }

  return (
    <div className={styles.picker}>
      <div className={styles.controls}>
        <div>
          <strong>Forecast location</strong>
          <span>Click the map or drag the pin to select a point.</span>
        </div>
        <div className={styles.buttons}>
          <button type="button" onClick={useGpsLocation}>Use my GPS location</button>
          <button type="button" onClick={onReset}>Use race circuit</button>
        </div>
      </div>
      <div className={styles.map} ref={mapElementRef} aria-label="Choose the forecast location on the map" />
      <div className={styles.footer}>
        <span>{location.latitude.toFixed(5)}, {location.longitude.toFixed(5)}</span>
        <span role="status" aria-live="polite">{gpsStatus}</span>
      </div>
    </div>
  )
}
