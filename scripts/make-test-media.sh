#!/usr/bin/env bash
# Builds three looping test clips that look like home security cameras, from
# Wikimedia Commons photos (credits below), with a wide-angle lens, sensor noise
# and, for the street camera, infrared night mode:
#   frontyard.mp4  mail carrier walking up to a house (person)
#   backyard.mp4   dog in a fenced yard (animal)
#   street.mp4     street at night, one pedestrian (person)
# Photos:
#   "Burthe Street, New Orleans 15 Feb 2023 - Mailman", Infrogmation of New Orleans, CC BY-SA 4.0
#     https://commons.wikimedia.org/wiki/File:Burthe_Street,_New_Orleans_15_Feb_2023_-_Mailman.jpg
#     (the For Sale sign is painted over with the hedge beside it)
#   "My dog in the backyard", St.ChromaLover15, CC BY 4.0
#     https://commons.wikimedia.org/wiki/File:My_dog_in_the_backyard.jpg
#   "DSC 8327 A quiet residential street at night ...", PattayaPatrol, CC BY-SA 4.0
#     https://commons.wikimedia.org/wiki/File:DSC_8327_A_quiet_residential_street_at_night_softly_lit_by_a_bright_streetlamp_as_a_lone_pedestrian_crosses_the_road_near_parked_scooters_and_small_homes.jpg
set -euo pipefail
cd "$(dirname "$0")/.."
out=data/testmedia; mkdir -p "$out/src"
thumb=https://upload.wikimedia.org/wikipedia/commons/thumb
# Wikimedia rejects requests without a descriptive User-Agent.
fetch() { [ -s "$out/src/$1" ] || curl -sSfL -A "apex-security-test-media (https://github.com/RobertsMattL/apex-security)" -o "$out/src/$1" "$2"; }
fetch mailman.jpg "$thumb/c/c6/Burthe_Street%2C_New_Orleans_15_Feb_2023_-_Mailman.jpg/1280px-Burthe_Street%2C_New_Orleans_15_Feb_2023_-_Mailman.jpg"
fetch dog.jpg     "$thumb/c/c9/My_dog_in_the_backyard.jpg/1280px-My_dog_in_the_backyard.jpg"
fetch street.jpg  "$thumb/0/01/DSC_8327_A_quiet_residential_street_at_night_softly_lit_by_a_bright_streetlamp_as_a_lone_pedestrian_crosses_the_road_near_parked_scooters_and_small_homes.jpg/1280px-DSC_8327_A_quiet_residential_street_at_night_softly_lit_by_a_bright_streetlamp_as_a_lone_pedestrian_crosses_the_road_near_parked_scooters_and_small_homes.jpg"

# Camera look: wide-angle barrel distortion, flat colour, vignette, live sensor noise.
lens="lenscorrection=k1=-0.10:k2=-0.02"
day="$lens,eq=saturation=0.82:contrast=1.06,vignette=PI/5,noise=alls=7:allf=t"
night="format=gray,eq=brightness=0.06:contrast=1.15:gamma=1.25,$lens,vignette=PI/4,noise=alls=12:allf=t"

# 20 s loop of one still, 1280x720 30 fps H.264, 1 s GOP. $2 = source, $3 = filter chain.
mk() {
  [ -s "$out/$1" ] && return
  ffmpeg -v error -y -loop 1 -t 20 -r 30 -i "$out/src/$2" -filter_complex "$3,scale=1280:720,format=yuv420p,setsar=1[v]" \
    -map "[v]" -c:v libx264 -preset veryfast -crf 26 -g 30 -profile:v main -pix_fmt yuv420p "$out/$1"
  echo "built $out/$1"
}
mk frontyard.mp4 mailman.jpg "[0]split[a][b];[b]crop=69:222:278:326[hedge];[a][hedge]overlay=350:326,crop=1246:701:17:0,$day"
mk backyard.mp4  dog.jpg     "[0]crop=888:500:236:0,$day"
mk street.mp4    street.jpg  "[0]crop=1280:720:0:133,$night"
