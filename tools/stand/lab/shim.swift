import Foundation
protocol ObservableObject: AnyObject {}
struct ObjectWillChangeStub { func send() {} }
extension ObservableObject { var objectWillChange: ObjectWillChangeStub { ObjectWillChangeStub() } }
@propertyWrapper struct Published<Value> {
    var wrappedValue: Value
    init(wrappedValue: Value) { self.wrappedValue = wrappedValue }
}
