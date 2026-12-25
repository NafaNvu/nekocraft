FROM alpine:3.23 AS build
RUN apk add --no-cache build-base cmake python3 git linux-headers
RUN apk add --no-cache argp-standalone musl-obstack-dev musl-fts-dev libucontext-dev && (apk add --no-cache error-standalone || (apk search error standalone; false))
RUN git clone --depth 1 https://github.com/ptitSeb/box64 /src && git -C /src log -1 --format=%H
RUN cmake -S /src -B /src/build -DARM64=1 -DBAD_SIGNAL=ON -DCMAKE_BUILD_TYPE=RelWithDebInfo \
 && cmake --build /src/build -j"$(nproc)" && strip /src/build/box64

FROM alpine:3.23
RUN apk add --no-cache ca-certificates libcurl libstdc++ libgcc musl-obstack musl-fts libucontext
COPY --from=build /src/build/box64 /usr/local/bin/box64
COPY --from=build /src/x64lib/ /usr/lib/box64-x86_64-linux-gnu/
