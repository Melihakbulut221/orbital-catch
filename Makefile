CXX := clang++
CXXFLAGS := -std=c++20 -O2 -Wall -Wextra -fobjc-arc
FRAMEWORKS := -framework Cocoa -framework CoreGraphics -framework CoreText -framework QuartzCore -framework AudioToolbox -framework ImageIO -framework UniformTypeIdentifiers

TARGET := spacex_lander
SRCS := src/game.cpp src/renderer.mm src/audio.mm src/main.mm

.PHONY: all run verify clean

all: $(TARGET)

$(TARGET): $(SRCS) src/physics.hpp src/game.hpp src/renderer.hpp src/audio.hpp
	$(CXX) $(CXXFLAGS) $(SRCS) -o $(TARGET) $(FRAMEWORKS)

run: $(TARGET)
	./$(TARGET)

verify: $(TARGET)
	mkdir -p build_verify
	./$(TARGET) --verify build_verify

clean:
	rm -rf $(TARGET) build_verify

.PHONY: test test-mac
test:
	mkdir -p build_verify
	$(CXX) -std=c++20 -O2 -Wall -Wextra -Isrc src/game.cpp tests/flight_regression.cpp -o build_verify/flight_tests
	./build_verify/flight_tests
	$(CXX) -std=c++20 -O2 -Wall -Wextra -Isrc src/game.cpp tests/new_flights.cpp -o build_verify/new_flights
	./build_verify/new_flights
	$(CXX) -std=c++20 -O2 -Wall -Wextra -Isrc src/game.cpp tests/training_feedback.cpp -o build_verify/training_feedback
	./build_verify/training_feedback
	$(CXX) -std=c++20 -O2 -Wall -Wextra -Isrc src/game.cpp tests/guidance.cpp -o build_verify/guidance
	./build_verify/guidance

test-mac: test
	$(CXX) $(CXXFLAGS) -Isrc src/game.cpp src/renderer.mm src/audio.mm tests/macos_flight.mm -o build_verify/flight_ui $(FRAMEWORKS)
	W="$(CURDIR)/build_verify" ./build_verify/flight_ui
	$(CXX) $(CXXFLAGS) -Isrc src/game.cpp src/renderer.mm src/audio.mm tests/macos_records.mm -o build_verify/flight_records $(FRAMEWORKS)
	W="$(CURDIR)/build_verify" ./build_verify/flight_records
