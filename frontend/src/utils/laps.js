export function mergeLaps(existing, incoming) {
  const lapsByKey = new Map()
  for (const lap of existing) {
    lapsByKey.set(`${lap.kartNumber}\u001f${lap.lapNumber}`, lap)
  }
  lapsByKey.set(`${incoming.kartNumber}\u001f${incoming.lapNumber}`, incoming)
  return [...lapsByKey.values()].sort((left, right) => left.lapNumber - right.lapNumber)
}

export function dedupeLaps(laps) {
  const lapsByKey = new Map()
  for (const lap of laps) {
    lapsByKey.set(`${lap.kartNumber}\u001f${lap.lapNumber}`, lap)
  }
  return [...lapsByKey.values()].sort((left, right) => left.lapNumber - right.lapNumber)
}

export function getHighestLapNumber(laps) {
  return laps.reduce((highest, lap) => {
    const lapNumber = Number(lap?.lapNumber)
    return Number.isFinite(lapNumber) ? Math.max(highest, lapNumber) : highest
  }, 0)
}
