# Sourced by build.sh with target-specific CMake arguments.
if [[ "$target" != android-armeabi-v7a ]]; then
    metal=OFF
    dynamic=OFF
    if [[ "$target" == ios-device ]]; then
        metal=ON
    elif [[ "$target" == android-arm64-v8a ]]; then
        dynamic=ON
        deps="$root/build/deps"
        cmake -S "$deps/SPIRV-Headers-vulkan-sdk-1.4.341.0" -B "$out/spirv" \
            -DSPIRV_HEADERS_ENABLE_TESTS=OFF -DCMAKE_INSTALL_PREFIX="$out/spirv/local"
        cmake --install "$out/spirv" --config Release >/dev/null
        vk_flags=(-DGGML_VULKAN=ON -DVulkan_GLSLC_EXECUTABLE="$ndk/shader-tools/$tag/glslc"
            # Only the optional Vulkan module needs the newer loader API.
            -DVulkan_LIBRARY="$tools/../sysroot/usr/lib/$triple/29/libvulkan.so"
            -DVulkan_INCLUDE_DIR="$deps/Vulkan-Headers-vulkan-sdk-1.4.341.0/include"
            -DSPIRV-Headers_DIR="$out/spirv/local/share/cmake/SPIRV-Headers")
    fi
    cmake -S "$root/build/deps/llama.cpp-b13171" -B "$out/llama-b13171" \
        -DCMAKE_BUILD_TYPE=Release -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
        -DBUILD_SHARED_LIBS="$dynamic" -DGGML_BACKEND_DL="$dynamic" \
        -DLLAMA_BUILD_COMMON=OFF -DLLAMA_BUILD_TOOLS=OFF \
        -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_SERVER=OFF -DLLAMA_BUILD_APP=OFF \
        -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_OPENSSL=OFF -DGGML_NATIVE=OFF \
        -DGGML_OPENMP=OFF -DGGML_METAL="$metal" -DGGML_METAL_EMBED_LIBRARY="$metal" \
        -DGGML_BLAS=OFF -DGGML_ACCELERATE=OFF \
        -DGGML_CPU_KLEIDIAI=OFF -DGGML_CCACHE=OFF -DGGML_CPU_ARM_ARCH=armv8-a \
        ${vk_flags[@]+"${vk_flags[@]}"} ${cmake_flags[@]+"${cmake_flags[@]}"}
    cmake --build "$out/llama-b13171" --target llama --parallel "$jobs"
    if [[ "$dynamic" == ON ]]; then
        jni="$root/build/jniLibs/$abi"
        mkdir -p "$jni"
        for lib in llama ggml ggml-base ggml-cpu ggml-vulkan; do
            "$tools/llvm-strip" --strip-unneeded "$out/llama-b13171/bin/lib$lib.so" -o "$jni/lib$lib.so"
        done
        for lib in ggml-hexagon ggml-opencl; do
            "$tools/llvm-strip" --strip-unneeded "$deps/snap-b13171/lib/lib$lib.so" -o "$jni/lib$lib.so"
        done
        cp "$tools/../sysroot/usr/lib/$triple/libc++_shared.so" "$jni/"
    fi
fi
