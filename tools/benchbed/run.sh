#!/bin/bash
# usage: run.sh <label> <mod: thorium|sodium|vanilla> <warmup> <seconds> [mac]
cd "$(dirname "$0")"
: "${JAVA_HOME:?set JAVA_HOME to a Java 25 JDK}"
SP=${BENCH_FILES:-$HOME/bench-files}  # holds dl/<jar name>.jar and world_base/
pkill -f "fabric.dli.env=clien[t]"; pkill Xvfb; sleep 1
rm -f run/mods/*.jar
case $2 in
  thorium) cp $SP/dl/thorium-5.7.0.jar run/mods/ ;;
  sodium) cp $SP/dl/sodium-0.9.2.jar run/mods/ ;;
  vanilla) ;;
  *) cp $SP/dl/$2.jar run/mods/ ;;
esac
if [ -d $SP/world_base ]; then rm -rf run/saves/benchworld; cp -r $SP/world_base run/saves/benchworld; fi
if [ "$5" = "mac" ]; then
  export MESA_GL_VERSION_OVERRIDE=4.1 MESA_GLSL_VERSION_OVERRIDE=410
  export MESA_EXTENSION_OVERRIDE="-GL_ARB_shader_draw_parameters -GL_ARB_multi_draw_indirect -GL_ARB_base_instance -GL_ARB_indirect_parameters -GL_ARB_compute_shader -GL_ARB_shader_storage_buffer_object -GL_ARB_shader_image_load_store -GL_ARB_clip_control -GL_ARB_direct_state_access -GL_ARB_buffer_storage -GL_KHR_no_error"
fi
export SDL_VIDEO_FORCE_EGL=${FORCE_EGL:-1} SDL_VIDEO_X11_FORCE_EGL=${FORCE_EGL:-1}
Xvfb :99 -screen 0 1920x1080x24 +extension GLX > /dev/null 2>&1 &
export DISPLAY=:99
timeout $(( $3 + $4 + 400 )) ./gradlew --no-daemon runClient -PquickPlay=benchworld -PwindowSize=${WIN:-1920x1080} -PjvmExtra="-Dbench.warmup=$3,-Dbench.seconds=$4,-Dbench.gpu=${GPUQ:-true}${EXTRA:+,$EXTRA}" > run/$1.log 2>&1
grep -a "\[bench\] RESULT\|\[bench\] GPU" run/$1.log | tail -2 | sed "s/^/$1: /"
pkill Xvfb
