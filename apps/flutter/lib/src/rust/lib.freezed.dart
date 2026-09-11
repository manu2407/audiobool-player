// GENERATED CODE - DO NOT MODIFY BY HAND
// coverage:ignore-file
// ignore_for_file: type=lint
// ignore_for_file: unused_element, deprecated_member_use, deprecated_member_use_from_same_package, use_function_type_syntax_for_parameters, unnecessary_const, avoid_init_to_null, invalid_override_different_default_values_named, prefer_expression_function_bodies, annotate_overrides, invalid_annotation_target, unnecessary_question_mark

part of 'lib.dart';

// **************************************************************************
// FreezedGenerator
// **************************************************************************

// dart format off
T _$identity<T>(T value) => value;

/// @nodoc
mixin _$CoreError {
  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType && other is CoreError);
  }

  @override
  int get hashCode => runtimeType.hashCode;

  @override
  String toString() {
    return 'CoreError()';
  }
}

/// @nodoc
class $CoreErrorCopyWith<$Res> {
  $CoreErrorCopyWith(CoreError _, $Res Function(CoreError) __);
}

/// Adds pattern-matching-related methods to [CoreError].
extension CoreErrorPatterns on CoreError {
  /// A variant of `map` that fallback to returning `orElse`.
  ///
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case final Subclass value:
  ///     return ...;
  ///   case _:
  ///     return orElse();
  /// }
  /// ```

  @optionalTypeArgs
  TResult maybeMap<TResult extends Object?>({
    TResult Function(CoreError_Database value)? database,
    TResult Function(CoreError_DatabaseLockPoisoned value)?
        databaseLockPoisoned,
    TResult Function(CoreError_ScanLockPoisoned value)? scanLockPoisoned,
    TResult Function(CoreError_WatcherLockPoisoned value)? watcherLockPoisoned,
    TResult Function(CoreError_Watcher value)? watcher,
    TResult Function(CoreError_Waveform value)? waveform,
    required TResult orElse(),
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database() when database != null:
        return database(_that);
      case CoreError_DatabaseLockPoisoned() when databaseLockPoisoned != null:
        return databaseLockPoisoned(_that);
      case CoreError_ScanLockPoisoned() when scanLockPoisoned != null:
        return scanLockPoisoned(_that);
      case CoreError_WatcherLockPoisoned() when watcherLockPoisoned != null:
        return watcherLockPoisoned(_that);
      case CoreError_Watcher() when watcher != null:
        return watcher(_that);
      case CoreError_Waveform() when waveform != null:
        return waveform(_that);
      case _:
        return orElse();
    }
  }

  /// A `switch`-like method, using callbacks.
  ///
  /// Callbacks receives the raw object, upcasted.
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case final Subclass value:
  ///     return ...;
  ///   case final Subclass2 value:
  ///     return ...;
  /// }
  /// ```

  @optionalTypeArgs
  TResult map<TResult extends Object?>({
    required TResult Function(CoreError_Database value) database,
    required TResult Function(CoreError_DatabaseLockPoisoned value)
        databaseLockPoisoned,
    required TResult Function(CoreError_ScanLockPoisoned value)
        scanLockPoisoned,
    required TResult Function(CoreError_WatcherLockPoisoned value)
        watcherLockPoisoned,
    required TResult Function(CoreError_Watcher value) watcher,
    required TResult Function(CoreError_Waveform value) waveform,
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database():
        return database(_that);
      case CoreError_DatabaseLockPoisoned():
        return databaseLockPoisoned(_that);
      case CoreError_ScanLockPoisoned():
        return scanLockPoisoned(_that);
      case CoreError_WatcherLockPoisoned():
        return watcherLockPoisoned(_that);
      case CoreError_Watcher():
        return watcher(_that);
      case CoreError_Waveform():
        return waveform(_that);
    }
  }

  /// A variant of `map` that fallback to returning `null`.
  ///
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case final Subclass value:
  ///     return ...;
  ///   case _:
  ///     return null;
  /// }
  /// ```

  @optionalTypeArgs
  TResult? mapOrNull<TResult extends Object?>({
    TResult? Function(CoreError_Database value)? database,
    TResult? Function(CoreError_DatabaseLockPoisoned value)?
        databaseLockPoisoned,
    TResult? Function(CoreError_ScanLockPoisoned value)? scanLockPoisoned,
    TResult? Function(CoreError_WatcherLockPoisoned value)? watcherLockPoisoned,
    TResult? Function(CoreError_Watcher value)? watcher,
    TResult? Function(CoreError_Waveform value)? waveform,
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database() when database != null:
        return database(_that);
      case CoreError_DatabaseLockPoisoned() when databaseLockPoisoned != null:
        return databaseLockPoisoned(_that);
      case CoreError_ScanLockPoisoned() when scanLockPoisoned != null:
        return scanLockPoisoned(_that);
      case CoreError_WatcherLockPoisoned() when watcherLockPoisoned != null:
        return watcherLockPoisoned(_that);
      case CoreError_Watcher() when watcher != null:
        return watcher(_that);
      case CoreError_Waveform() when waveform != null:
        return waveform(_that);
      case _:
        return null;
    }
  }

  /// A variant of `when` that fallback to an `orElse` callback.
  ///
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case Subclass(:final field):
  ///     return ...;
  ///   case _:
  ///     return orElse();
  /// }
  /// ```

  @optionalTypeArgs
  TResult maybeWhen<TResult extends Object?>({
    TResult Function(String field0)? database,
    TResult Function()? databaseLockPoisoned,
    TResult Function()? scanLockPoisoned,
    TResult Function()? watcherLockPoisoned,
    TResult Function(String field0)? watcher,
    TResult Function(String field0)? waveform,
    required TResult orElse(),
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database() when database != null:
        return database(_that.field0);
      case CoreError_DatabaseLockPoisoned() when databaseLockPoisoned != null:
        return databaseLockPoisoned();
      case CoreError_ScanLockPoisoned() when scanLockPoisoned != null:
        return scanLockPoisoned();
      case CoreError_WatcherLockPoisoned() when watcherLockPoisoned != null:
        return watcherLockPoisoned();
      case CoreError_Watcher() when watcher != null:
        return watcher(_that.field0);
      case CoreError_Waveform() when waveform != null:
        return waveform(_that.field0);
      case _:
        return orElse();
    }
  }

  /// A `switch`-like method, using callbacks.
  ///
  /// As opposed to `map`, this offers destructuring.
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case Subclass(:final field):
  ///     return ...;
  ///   case Subclass2(:final field2):
  ///     return ...;
  /// }
  /// ```

  @optionalTypeArgs
  TResult when<TResult extends Object?>({
    required TResult Function(String field0) database,
    required TResult Function() databaseLockPoisoned,
    required TResult Function() scanLockPoisoned,
    required TResult Function() watcherLockPoisoned,
    required TResult Function(String field0) watcher,
    required TResult Function(String field0) waveform,
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database():
        return database(_that.field0);
      case CoreError_DatabaseLockPoisoned():
        return databaseLockPoisoned();
      case CoreError_ScanLockPoisoned():
        return scanLockPoisoned();
      case CoreError_WatcherLockPoisoned():
        return watcherLockPoisoned();
      case CoreError_Watcher():
        return watcher(_that.field0);
      case CoreError_Waveform():
        return waveform(_that.field0);
    }
  }

  /// A variant of `when` that fallback to returning `null`
  ///
  /// It is equivalent to doing:
  /// ```dart
  /// switch (sealedClass) {
  ///   case Subclass(:final field):
  ///     return ...;
  ///   case _:
  ///     return null;
  /// }
  /// ```

  @optionalTypeArgs
  TResult? whenOrNull<TResult extends Object?>({
    TResult? Function(String field0)? database,
    TResult? Function()? databaseLockPoisoned,
    TResult? Function()? scanLockPoisoned,
    TResult? Function()? watcherLockPoisoned,
    TResult? Function(String field0)? watcher,
    TResult? Function(String field0)? waveform,
  }) {
    final _that = this;
    switch (_that) {
      case CoreError_Database() when database != null:
        return database(_that.field0);
      case CoreError_DatabaseLockPoisoned() when databaseLockPoisoned != null:
        return databaseLockPoisoned();
      case CoreError_ScanLockPoisoned() when scanLockPoisoned != null:
        return scanLockPoisoned();
      case CoreError_WatcherLockPoisoned() when watcherLockPoisoned != null:
        return watcherLockPoisoned();
      case CoreError_Watcher() when watcher != null:
        return watcher(_that.field0);
      case CoreError_Waveform() when waveform != null:
        return waveform(_that.field0);
      case _:
        return null;
    }
  }
}

/// @nodoc

class CoreError_Database extends CoreError {
  const CoreError_Database(this.field0) : super._();

  final String field0;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @JsonKey(includeFromJson: false, includeToJson: false)
  @pragma('vm:prefer-inline')
  $CoreError_DatabaseCopyWith<CoreError_Database> get copyWith =>
      _$CoreError_DatabaseCopyWithImpl<CoreError_Database>(this, _$identity);

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_Database &&
            (identical(other.field0, field0) || other.field0 == field0));
  }

  @override
  int get hashCode => Object.hash(runtimeType, field0);

  @override
  String toString() {
    return 'CoreError.database(field0: $field0)';
  }
}

/// @nodoc
abstract mixin class $CoreError_DatabaseCopyWith<$Res>
    implements $CoreErrorCopyWith<$Res> {
  factory $CoreError_DatabaseCopyWith(
          CoreError_Database value, $Res Function(CoreError_Database) _then) =
      _$CoreError_DatabaseCopyWithImpl;
  @useResult
  $Res call({String field0});
}

/// @nodoc
class _$CoreError_DatabaseCopyWithImpl<$Res>
    implements $CoreError_DatabaseCopyWith<$Res> {
  _$CoreError_DatabaseCopyWithImpl(this._self, this._then);

  final CoreError_Database _self;
  final $Res Function(CoreError_Database) _then;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @pragma('vm:prefer-inline')
  $Res call({
    Object? field0 = null,
  }) {
    return _then(CoreError_Database(
      null == field0
          ? _self.field0
          : field0 // ignore: cast_nullable_to_non_nullable
              as String,
    ));
  }
}

/// @nodoc

class CoreError_DatabaseLockPoisoned extends CoreError {
  const CoreError_DatabaseLockPoisoned() : super._();

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_DatabaseLockPoisoned);
  }

  @override
  int get hashCode => runtimeType.hashCode;

  @override
  String toString() {
    return 'CoreError.databaseLockPoisoned()';
  }
}

/// @nodoc

class CoreError_ScanLockPoisoned extends CoreError {
  const CoreError_ScanLockPoisoned() : super._();

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_ScanLockPoisoned);
  }

  @override
  int get hashCode => runtimeType.hashCode;

  @override
  String toString() {
    return 'CoreError.scanLockPoisoned()';
  }
}

/// @nodoc

class CoreError_WatcherLockPoisoned extends CoreError {
  const CoreError_WatcherLockPoisoned() : super._();

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_WatcherLockPoisoned);
  }

  @override
  int get hashCode => runtimeType.hashCode;

  @override
  String toString() {
    return 'CoreError.watcherLockPoisoned()';
  }
}

/// @nodoc

class CoreError_Watcher extends CoreError {
  const CoreError_Watcher(this.field0) : super._();

  final String field0;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @JsonKey(includeFromJson: false, includeToJson: false)
  @pragma('vm:prefer-inline')
  $CoreError_WatcherCopyWith<CoreError_Watcher> get copyWith =>
      _$CoreError_WatcherCopyWithImpl<CoreError_Watcher>(this, _$identity);

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_Watcher &&
            (identical(other.field0, field0) || other.field0 == field0));
  }

  @override
  int get hashCode => Object.hash(runtimeType, field0);

  @override
  String toString() {
    return 'CoreError.watcher(field0: $field0)';
  }
}

/// @nodoc
abstract mixin class $CoreError_WatcherCopyWith<$Res>
    implements $CoreErrorCopyWith<$Res> {
  factory $CoreError_WatcherCopyWith(
          CoreError_Watcher value, $Res Function(CoreError_Watcher) _then) =
      _$CoreError_WatcherCopyWithImpl;
  @useResult
  $Res call({String field0});
}

/// @nodoc
class _$CoreError_WatcherCopyWithImpl<$Res>
    implements $CoreError_WatcherCopyWith<$Res> {
  _$CoreError_WatcherCopyWithImpl(this._self, this._then);

  final CoreError_Watcher _self;
  final $Res Function(CoreError_Watcher) _then;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @pragma('vm:prefer-inline')
  $Res call({
    Object? field0 = null,
  }) {
    return _then(CoreError_Watcher(
      null == field0
          ? _self.field0
          : field0 // ignore: cast_nullable_to_non_nullable
              as String,
    ));
  }
}

/// @nodoc

class CoreError_Waveform extends CoreError {
  const CoreError_Waveform(this.field0) : super._();

  final String field0;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @JsonKey(includeFromJson: false, includeToJson: false)
  @pragma('vm:prefer-inline')
  $CoreError_WaveformCopyWith<CoreError_Waveform> get copyWith =>
      _$CoreError_WaveformCopyWithImpl<CoreError_Waveform>(this, _$identity);

  @override
  bool operator ==(Object other) {
    return identical(this, other) ||
        (other.runtimeType == runtimeType &&
            other is CoreError_Waveform &&
            (identical(other.field0, field0) || other.field0 == field0));
  }

  @override
  int get hashCode => Object.hash(runtimeType, field0);

  @override
  String toString() {
    return 'CoreError.waveform(field0: $field0)';
  }
}

/// @nodoc
abstract mixin class $CoreError_WaveformCopyWith<$Res>
    implements $CoreErrorCopyWith<$Res> {
  factory $CoreError_WaveformCopyWith(
          CoreError_Waveform value, $Res Function(CoreError_Waveform) _then) =
      _$CoreError_WaveformCopyWithImpl;
  @useResult
  $Res call({String field0});
}

/// @nodoc
class _$CoreError_WaveformCopyWithImpl<$Res>
    implements $CoreError_WaveformCopyWith<$Res> {
  _$CoreError_WaveformCopyWithImpl(this._self, this._then);

  final CoreError_Waveform _self;
  final $Res Function(CoreError_Waveform) _then;

  /// Create a copy of CoreError
  /// with the given fields replaced by the non-null parameter values.
  @pragma('vm:prefer-inline')
  $Res call({
    Object? field0 = null,
  }) {
    return _then(CoreError_Waveform(
      null == field0
          ? _self.field0
          : field0 // ignore: cast_nullable_to_non_nullable
              as String,
    ));
  }
}

// dart format on
