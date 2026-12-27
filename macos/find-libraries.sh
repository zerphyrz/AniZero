# The libraries of the player look for each other in the folders of the computer they were made on,
# this makes them look next to themselves.
find_libraries() { # install_name_tool objdump folder
    local library path is_first
    for library in "$3"/lib*.dylib; do
        "$2" --macho --dylibs-used "$library" | tail -n +2 | grep -q '@rpath/' || continue
        chmod u+w "$library"
        is_first=1
        while read -r path; do
            [ "$path" = @loader_path ] && is_first= && continue
            if [ "$is_first" ]; then
                "$1" -rpath "$path" @loader_path "$library"
                is_first=
            else
                "$1" -delete_rpath "$path" "$library"
            fi
        done < <("$2" --macho --rpaths "$library" | tail -n +2)
        [ -z "$is_first" ] || "$1" -add_rpath @loader_path "$library"
    done
}
